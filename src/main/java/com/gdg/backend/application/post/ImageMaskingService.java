package com.gdg.backend.application.post;

import com.gdg.backend.application.AiCalls;
import com.gdg.backend.application.AiServerUnavailableException;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.ImageMediaType;
import com.gdg.backend.domain.post.PostImage;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.AiServerClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

/**
 * 습득물 사진의 개인정보를 AI 서버로 가린다. 공개되는 사진은 항상 서버에서 가린 결과만 저장하고
 * 원본은 보관하지 않는다(클라이언트의 미리보기 마스킹은 신뢰하지 않는다).
 *
 * <p>ai.mask.enabled=false(로컬 개발·테스트용)면 원본을 그대로 돌려준다. 켜져 있는데 AI 서버를
 * 쓸 수 없으면 가리지 않은 사진이 공개되지 않도록 요청을 실패시킨다.
 */
@Service
public class ImageMaskingService {

    /** posts 사진 컬럼 크기. AI 서버의 결과 JPEG 상한(mask_max_bytes)과 같다. */
    static final int MAX_MASKED_BYTES = 1_048_576;

    private final ObjectProvider<AiServerClient> aiClient;
    private final boolean enabled;

    public ImageMaskingService(ObjectProvider<AiServerClient> aiClient,
                               @Value("${ai.mask.enabled:true}") boolean enabled) {
        this.aiClient = aiClient;
        this.enabled = enabled;
    }

    /** 습득글에 올리는 새 사진만 가린다. 분실글 사진과 사진이 없는 요청은 그대로 돌려준다. */
    public PostImage forPost(PostType type, PostImage upload) {
        if (upload == null || type != PostType.FOUND) {
            return upload;
        }
        return new PostImage(mask(upload.getData(), upload.getMediaType()));
    }

    /** PNG/JPEG 바이트를 가린 JPEG로 바꾼다. 꺼져 있으면 원본을 돌려준다. */
    public byte[] mask(byte[] original, String mediaType) {
        if (!enabled) {
            return original;
        }
        AiServerClient client = aiClient.getIfAvailable();
        if (client == null) {
            throw new AiServerUnavailableException("이미지 마스킹 서비스를 사용할 수 없습니다.");
        }
        var image = new ByteArrayResource(original) {
            @Override
            public String getFilename() {
                return "image";
            }
        };
        byte[] masked = AiCalls.translate(() -> client.mask(image, MediaType.parseMediaType(mediaType)));
        requireUsable(masked);
        return masked;
    }

    private static void requireUsable(byte[] masked) {
        if (masked == null || masked.length == 0 || masked.length > MAX_MASKED_BYTES) {
            throw new AiServerUnavailableException("이미지 마스킹 서비스가 올바르지 않은 응답을 반환했습니다.");
        }
        try {
            ImageMediaType.detect(masked);
        } catch (DomainException e) {
            throw new AiServerUnavailableException("이미지 마스킹 서비스가 올바르지 않은 응답을 반환했습니다.", e);
        }
    }
}
