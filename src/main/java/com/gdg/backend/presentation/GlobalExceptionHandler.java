package com.gdg.backend.presentation;

import com.gdg.backend.application.AiServerUnavailableException;
import com.gdg.backend.application.AttemptExpiredException;
import com.gdg.backend.application.DuplicateException;
import com.gdg.backend.application.NicknameGenerationException;
import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.domain.DomainException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public String handleNotFound(NotFoundException exception) {
        return exception.getMessage();
    }

    @ExceptionHandler(AttemptExpiredException.class)
    @ResponseStatus(HttpStatus.GONE)
    public String handleAttemptExpired(AttemptExpiredException exception) {
        return exception.getMessage();
    }

    @ExceptionHandler(DuplicateException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    public String handleDuplicate(DuplicateException exception) {
        return exception.getMessage();
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String handleValidation(MethodArgumentNotValidException exception) {
        return exception.getBindingResult()
                .getFieldErrors()
                .getFirst()
                .getDefaultMessage();
    }

    @ExceptionHandler(NicknameGenerationException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public String handleNicknameGenerationException(NicknameGenerationException exception) {
        return exception.getMessage();
    }

    @ExceptionHandler(AiServerUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String handleAiServerUnavailable(AiServerUnavailableException exception) {
        // 원인을 로그에 남긴다. 그동안은 응답 메시지만 남고 원인이 기록되지 않았다.
        log.warn("AI 서버 호출 실패: {}", exception.getMessage(), exception);
        return exception.getMessage();
    }

    @ExceptionHandler(DomainException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String handleDomainException(DomainException exception) {
        return exception.getMessage();
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    @ResponseStatus(HttpStatus.PAYLOAD_TOO_LARGE)
    public String handleMaxUploadSize(MaxUploadSizeExceededException exception) {
        return "사진은 10MB 이하로 올려주세요.";
    }

    /**
     * multipart 본문을 읽지 못한 경우(대표적으로 boundary 누락). 클라이언트 요청 형식 문제이므로 500이 아니라 400으로 알린다.
     * 앱에서 Content-Type 헤더를 직접 "multipart/form-data"로 지정하면 boundary가 빠져 이 오류가 난다.
     */
    @ExceptionHandler(MultipartException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public String handleMultipart(MultipartException exception) {
        return "multipart 요청을 읽을 수 없습니다. Content-Type 헤더를 직접 지정하지 말고 FormData를 그대로 보내주세요.";
    }
}
