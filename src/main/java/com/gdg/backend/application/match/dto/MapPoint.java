package com.gdg.backend.application.match.dto;

import com.gdg.backend.domain.DomainException;
import com.gdg.backend.infra.ai.dto.AiLocation;
import java.math.BigDecimal;

/** 캠퍼스 SVG 지도(viewBox 0 0 1252 1298) 위의 좌표. */
public record MapPoint(BigDecimal x, BigDecimal y) {

    private static final BigDecimal MAX_X = BigDecimal.valueOf(1252);
    private static final BigDecimal MAX_Y = BigDecimal.valueOf(1298);

    public MapPoint {
        if (x == null || y == null) {
            throw new DomainException("지도 좌표를 입력해주세요.");
        }
        if (x.signum() < 0 || x.compareTo(MAX_X) > 0 || y.signum() < 0 || y.compareTo(MAX_Y) > 0) {
            throw new DomainException("지도 좌표 범위를 확인해주세요.");
        }
    }

    public AiLocation toAiLocation() {
        return new AiLocation(x, y);
    }
}
