package com.gdg.backend.infra.ai.dto;

import java.util.List;

/** embedding은 768차원 SigLIP2 벡터, category는 AI 서버가 분류한 물품 카테고리(분류 실패 시 OTHER). */
public record AiEmbeddingResponse(List<Double> embedding, String category) {
}
