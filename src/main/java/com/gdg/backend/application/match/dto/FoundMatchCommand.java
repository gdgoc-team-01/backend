package com.gdg.backend.application.match.dto;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.ImageMediaType;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.infra.ai.dto.FoundMatchRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import org.springframework.web.multipart.MultipartFile;

/** 등록 전 습득 게시글 초안으로 분실 게시글 후보를 찾기 위한 입력. */
public record FoundMatchCommand(String itemName, String description, MultipartFile image,
                                OffsetDateTime foundAt, MapPoint location) {

    public FoundMatchCommand {
        Post.requireValidItemName(itemName);
        if (description != null && description.isBlank()) {
            description = null;
        }
        if (image == null || image.isEmpty()) {
            throw new DomainException("습득 이미지를 첨부해주세요.");
        }
        try {
            ImageMediaType.detect(image.getBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (foundAt == null) {
            throw new DomainException("습득 시각을 입력해주세요.");
        }
        if (location == null) {
            throw new DomainException("지도 좌표를 입력해주세요.");
        }
    }

    /** 사진만 바꾼 같은 입력(예: 마스킹한 사진으로 교체). */
    public FoundMatchCommand withImage(MultipartFile replacement) {
        return new FoundMatchCommand(itemName, description, replacement, foundAt, location);
    }

    public FoundMatchRequest toAiRequest() {
        return new FoundMatchRequest(itemName, description, image, foundAt, location.toAiLocation());
    }
}
