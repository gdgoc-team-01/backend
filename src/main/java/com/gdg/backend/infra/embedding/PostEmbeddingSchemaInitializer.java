package com.gdg.backend.infra.embedding;

import java.sql.Connection;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/**
 * AI 서버가 설정된 경우 post_embeddings 테이블(pgvector)을 만든다. posts 테이블이 만들어진 뒤에 실행된다.
 * pgvector가 없는 DB에서는 앱 기동을 막지 않고 오류만 남긴다(이 경우 임베딩 저장은 실패한다).
 * PostgreSQL이 아닌 DB(로컬 H2 등)에서는 건너뛴다.
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "ai.server", name = "base-url")
@RequiredArgsConstructor
public class PostEmbeddingSchemaInitializer implements ApplicationRunner {

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            if (!"PostgreSQL".equalsIgnoreCase(product)) {
                log.info("{} 데이터베이스에서는 post_embeddings 테이블을 만들지 않습니다.", product);
                return;
            }
            new ResourceDatabasePopulator(new ClassPathResource("db/post-embeddings.sql")).populate(connection);
        } catch (Exception e) {
            log.error("post_embeddings 테이블을 만들지 못했습니다. pgvector가 설치된 PostgreSQL이 필요하며, "
                    + "그 전까지 임베딩 저장은 실패합니다.", e);
        }
    }
}
