package com.gdg.backend.presentation.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReadChatRoomRequest {

    @NotNull
    @Positive
    private Long lastReadMessageId;
}
