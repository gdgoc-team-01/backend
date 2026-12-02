package com.gdg.backend.application;

/** 매칭 시도의 입력 보관 기간이 지나 재실행할 수 없는 경우. */
public class AttemptExpiredException extends RuntimeException {
    public AttemptExpiredException(String message) {
        super(message);
    }
}
