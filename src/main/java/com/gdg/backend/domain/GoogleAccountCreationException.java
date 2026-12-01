package com.gdg.backend.domain;

public class GoogleAccountCreationException extends RuntimeException {
    public GoogleAccountCreationException(Throwable cause) {
        super("Google 계정으로 가입한 회원을 저장하지 못했습니다.", cause);
    }
}
