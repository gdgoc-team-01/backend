package com.gdg.backend.presentation.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SendChatMessageRequest {

    private String messageType;
    private String content;
    private String imageUrl;
}
