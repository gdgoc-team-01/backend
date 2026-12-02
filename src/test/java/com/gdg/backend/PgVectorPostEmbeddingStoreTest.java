package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gdg.backend.infra.embedding.PgVectorPostEmbeddingStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class PgVectorPostEmbeddingStoreTest {

    @Test
    void vectorIsFormattedAsPgvectorText() {
        List<Double> embedding = new ArrayList<>(Collections.nCopies(768, 0.5));
        embedding.set(0, -1.25);
        embedding.set(767, 1.0E-5);

        String text = PgVectorPostEmbeddingStore.toVectorText(embedding);

        assertThat(text).startsWith("[-1.25,0.5,").endsWith(",0.5,1.0E-5]");
        assertThat(text.chars().filter(c -> c == ',').count()).isEqualTo(767);
    }

    @Test
    void wrongDimensionsAreRejected() {
        assertThatThrownBy(() -> PgVectorPostEmbeddingStore.toVectorText(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PgVectorPostEmbeddingStore.toVectorText(List.of(0.1, 0.2)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PgVectorPostEmbeddingStore.toVectorText(
                IntStream.range(0, 769).mapToObj(i -> 0.1).toList()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nonFiniteValuesAreRejected() {
        for (Double bad : new Double[] {Double.NaN, Double.POSITIVE_INFINITY, null}) {
            List<Double> embedding = new ArrayList<>(Collections.nCopies(768, 0.1));
            embedding.set(10, bad);
            assertThatThrownBy(() -> PgVectorPostEmbeddingStore.toVectorText(embedding))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
