## 로컬 Docker 실행

Docker Desktop 실행 및 환경변수 설정 후
다음 명령어를 실행합니다.

```bash
./gradlew clean bootJar && docker compose up -d --build
```

Dockerfile은 Gradle에서 생성한 JAR 파일을 사용하므로
소스 코드 변경 시 반드시 Gradle 빌드를 먼저 수행해야 합니다.

## AI 서버와 DB 공유

AI 서버는 매칭할 때 이 서비스의 PostgreSQL을 직접 조회합니다(읽기 전용). 백엔드가 게시글과 임베딩을 저장하고, AI 서버는 임베딩 생성·카테고리 분류 결과만 응답으로 돌려줍니다.

- AI 서버가 읽는 컬럼: `posts`의 `id`, `post_type`, `item_name`, `description`, `location_x`, `location_y`, `last_seen_at`, `noticed_missing_at`, `found_at`, `category`, `status`. 이름을 바꾸면 AI 서버 SQL도 함께 바꿔야 합니다.
- 이미 운영 중인 DB의 `posts`에는 `post_type`이 없고 `type` 컬럼이 있습니다. `ddl-auto: update`는 컬럼 이름을 바꾸지 않고 새 컬럼을 추가하므로, 이 변경을 배포하기 **전에** 아래 SQL을 한 번 실행해야 합니다(안 하면 기존 `type`이 NOT NULL로 남아 게시글 저장이 실패합니다).

  ```sql
  ALTER TABLE posts RENAME COLUMN type TO post_type;
  ```
- `category`는 AI가 분류한 값(기본 `OTHER`), `status`는 `OPEN`/`RESOLVED`(기본 `OPEN`)입니다. AI 서버는 `OPEN` 게시글만 후보로 조회합니다.
- 임베딩은 `post_embeddings(post_id UNIQUE, embedding vector(768))`에 저장합니다. pgvector가 필요하므로 PostgreSQL 이미지는 `pgvector/pgvector:pg17`을 사용합니다.
- `ai.server.base-url`을 설정하면 시작할 때 `post_embeddings` 테이블을 만듭니다(PostgreSQL에서만). pgvector가 없으면 오류 로그만 남기고 앱은 계속 실행되지만 임베딩 저장은 실패합니다.
- 컬럼명을 `location_x`, `location_y`로 바꾸기 전에 만들어진 `locationx`, `locationy` 컬럼은 더 이상 쓰지 않습니다. 운영 DB에서는 필요하면 직접 삭제하세요.
