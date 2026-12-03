package com.gdg.backend.infra.ai;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * readTimeout: 습득 사진 매칭은 AI가 이미지 임베딩과 Gemini 이미지 분류(자체 타임아웃 30초, 재시도 포함)를 함께 하므로
 * 30초로는 정상 요청도 끊길 수 있다. 넉넉하게 90초로 둔다.
 */
@ConfigurationProperties("ai.server")
public record AiServerProperties(
        URI baseUrl,
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("90s") Duration readTimeout
) {
}
