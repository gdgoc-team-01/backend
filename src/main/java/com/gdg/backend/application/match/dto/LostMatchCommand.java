package com.gdg.backend.application.match.dto;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.infra.ai.dto.LostMatchRequest;
import java.time.OffsetDateTime;

/** 등록 전 분실 게시글 초안으로 습득 게시글 후보를 찾기 위한 입력. */
public record LostMatchCommand(String itemName, String description, OffsetDateTime lastSeenAt,
                               OffsetDateTime noticedMissingAt, MapPoint location) {

    public LostMatchCommand {
        if (itemName == null || itemName.isBlank()) {
            throw new DomainException("물건 이름을 입력해주세요.");
        }
        if (description == null || description.isBlank()) {
            throw new DomainException("분실물 설명을 입력해주세요.");
        }
        if (lastSeenAt == null || noticedMissingAt == null || lastSeenAt.isAfter(noticedMissingAt)) {
            throw new DomainException("마지막 확인 시각은 분실 인지 시각보다 늦을 수 없습니다.");
        }
        if (location == null) {
            throw new DomainException("지도 좌표를 입력해주세요.");
        }
    }

    public LostMatchRequest toAiRequest() {
        return new LostMatchRequest(itemName, description, lastSeenAt, noticedMissingAt,
                location.toAiLocation());
    }
}
