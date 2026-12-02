package com.gdg.backend.application;

/** AI 서버를 사용할 수 없거나 비정상 응답을 준 경우. 빈 매칭 결과로 바꾸지 않고 호출자에게 알린다. */
public class AiServerUnavailableException extends RuntimeException {
    public AiServerUnavailableException(String message) {
        super(message);
    }

    public AiServerUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
