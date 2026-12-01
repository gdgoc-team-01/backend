package com.gdg.backend.application.match.dto;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.ImageMediaType;
import com.gdg.backend.infra.ai.dto.FoundMatchRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.OffsetDateTime;
import org.springframework.web.multipart.MultipartFile;

/** 등록 전 습득 게시글 초안으로 분실 게시글 후보를 찾기 위한 입력. */
public record FoundMatchCommand(String itemName, String description, MultipartFile image,
                                OffsetDateTime foundAt, MapPoint location) {

    public FoundMatchCommand {
        if (itemName == null || itemName.isBlank()) {
            throw new DomainException("물건 이름을 입력해주세요.");
        }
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

    public FoundMatchRequest toAiRequest() {
        return new FoundMatchRequest(itemName, description, image, foundAt, location.toAiLocation());
    }
}
