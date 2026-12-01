package com.gdg.backend.application.post;

/** AI 서버가 분류한 카테고리가 게시글에 반영되고 커밋된 뒤 발행되는 이벤트. */
public record PostCategorized(Long postId) {
}
