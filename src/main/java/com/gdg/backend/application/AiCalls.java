package com.gdg.backend.application;

import com.gdg.backend.domain.DomainException;
import java.util.function.Supplier;
import java.net.SocketTimeoutException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * AI 서버 호출 오류를 API 오류로 바꾼다. 사용자가 고칠 수 있는 요청 문제(이미지 용량·형식, 검증 실패)는
 * 400으로, 서버 장애·타임아웃은 503으로 알린다. 장애를 빈 결과로 바꾸지 않는다.
 * 503 메시지 끝에 사유(시간 초과, 연결 실패, AI 서버 상태 코드)를 붙여 서버 로그 없이도 원인을 좁힐 수 있게 한다.
 */
public final class AiCalls {

    private static final String UNAVAILABLE = "AI 서비스를 사용할 수 없습니다.";

    private AiCalls() {
    }

    public static <T> T translate(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 413 || status == 415) {
                throw new DomainException("이미지를 처리할 수 없습니다. 다른 사진으로 시도해주세요.");
            }
            if (status == 422) {
                throw new DomainException("입력 정보를 확인해주세요.");
            }
            throw new AiServerUnavailableException(UNAVAILABLE + " (AI 서버 오류 " + status + ")", e);
        } catch (ResourceAccessException e) {
            String reason = e.getCause() instanceof SocketTimeoutException ? "응답 시간 초과" : "AI 서버 연결 실패";
            throw new AiServerUnavailableException(UNAVAILABLE + " (" + reason + ")", e);
        } catch (RestClientException e) {
            throw new AiServerUnavailableException(UNAVAILABLE + " (AI 응답 처리 실패)", e);
        }
    }
}
