-- AI 서버가 매칭 시 직접 조회하는 임베딩 테이블. pgvector가 필요하다.
-- 백엔드가 임베딩을 저장하고 AI 서버는 읽기만 한다. posts 테이블이 만들어진 뒤 실행된다.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE IF NOT EXISTS post_embeddings (
    id        BIGSERIAL PRIMARY KEY,
    post_id   BIGINT NOT NULL UNIQUE REFERENCES posts (id) ON DELETE CASCADE,
    embedding VECTOR(768) NOT NULL
);
