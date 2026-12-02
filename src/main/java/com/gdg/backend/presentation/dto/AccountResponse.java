package com.gdg.backend.presentation.dto;

import com.gdg.backend.domain.User;

/** 로그인한 본인의 정보. 이메일을 포함하므로 본인 전용 API에서만 사용한다. */
public record AccountResponse(String id, String email, String nickname) {

    public static AccountResponse from(User user) {
        return new AccountResponse(user.getId().toString(), user.getEmail(), user.getNickname());
    }
}
