package com.gdg.backend.application.post;

import java.util.List;

/** AI 서버가 만든 게시글 임베딩을 저장한다. 같은 게시글은 덮어쓴다. */
public interface PostEmbeddingStore {

    void save(Long postId, List<Double> embedding);
}
