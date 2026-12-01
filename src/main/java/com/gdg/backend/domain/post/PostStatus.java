package com.gdg.backend.domain.post;

/**
 * 게시글 진행 상태. 저장 값(OPEN/RESOLVED)은 AI 서버가 검색 대상을 고르는 posts.status 값과 같다(AI 서버는 OPEN
 * 게시글만 매칭 후보로 조회한다). 프론트 API에서는 OPEN은 incomplete, RESOLVED는 completed로 표현한다.
 */
public enum PostStatus {

    OPEN,
    RESOLVED
}
