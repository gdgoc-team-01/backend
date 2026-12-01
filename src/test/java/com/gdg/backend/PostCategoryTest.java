package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.gdg.backend.domain.post.PostCategory;
import org.junit.jupiter.api.Test;

class PostCategoryTest {

    @Test
    void aiCodesAreConverted() {
        assertThat(PostCategory.fromAi("WALLET")).isEqualTo(PostCategory.WALLET);
        assertThat(PostCategory.fromAi(" earphones ")).isEqualTo(PostCategory.EARPHONES);
        assertThat(PostCategory.fromAi("OTHER")).isEqualTo(PostCategory.OTHER);
    }

    @Test
    void missingOrUnknownCodesBecomeOther() {
        assertThat(PostCategory.fromAi(null)).isEqualTo(PostCategory.OTHER);
        assertThat(PostCategory.fromAi("")).isEqualTo(PostCategory.OTHER);
        assertThat(PostCategory.fromAi("UNKNOWN")).isEqualTo(PostCategory.OTHER);
        assertThat(PostCategory.fromAi("SPACESHIP")).isEqualTo(PostCategory.OTHER);
    }
}
