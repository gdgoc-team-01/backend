package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.gdg.backend.infra.embedding.PostEmbeddingSchemaInitializer;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = "ai.server.base-url=http://localhost:9")
@ActiveProfiles("local")
class PostEmbeddingSchemaInitializerTest {

    @Autowired PostEmbeddingSchemaInitializer initializer;
    @Autowired EntityManager entityManager;

    @Test
    void nonPostgresDatabasesAreSkippedWithoutError() {
        assertThatCode(() -> initializer.run(new DefaultApplicationArguments())).doesNotThrowAnyException();

        Number tables = (Number) entityManager.createNativeQuery(
                "select count(*) from information_schema.tables where upper(table_name) = 'POST_EMBEDDINGS'")
                .getSingleResult();
        assertThat(tables.intValue()).isZero();
    }
}
