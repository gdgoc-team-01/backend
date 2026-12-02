package com.gdg.backend.infra.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** AI 서버의 LostText 스키마는 extra="forbid"이므로 item_name, description 외 필드를 보내면 422가 난다. */
public record LostEmbedRequest(
        @JsonProperty("item_name") String itemName,
        String description
) {
}
