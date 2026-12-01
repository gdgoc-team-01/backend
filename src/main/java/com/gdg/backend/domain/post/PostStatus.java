package com.gdg.backend.domain.post;

/** 게시글 진행 상태. AI 서버는 OPEN 게시글만 매칭 후보로 조회한다. */
public enum PostStatus {

    OPEN,
    RESOLVED
}
