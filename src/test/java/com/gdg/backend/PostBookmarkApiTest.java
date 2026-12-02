package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gdg.backend.application.post.PostBookmarkService;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostFavoriteRepository;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.domain.post.RecentPostView;
import com.gdg.backend.domain.post.RecentPostViewRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class PostBookmarkApiTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired PostFavoriteRepository favorites;
    @Autowired RecentPostViewRepository recents;
    @Autowired PostBookmarkService bookmarks;
    private ApiTestSupport support;

    @BeforeEach
    void setUp() {
        support = new ApiTestSupport(mvc, users);
    }

    @Test
    void favoritesAreListedNewestFirstAndFavoritingTwiceIsHarmless() throws Exception {
        MockHttpSession me = support.registerAndLogin("bm-fav");
        Post first = posts.save(foundPost("첫 번째"));
        Post second = posts.save(foundPost("두 번째"));

        mvc.perform(support.signed(me, put("/api/me/favorites/" + first.getId()))).andExpect(status().isNoContent());
        mvc.perform(support.signed(me, put("/api/me/favorites/" + first.getId()))).andExpect(status().isNoContent());
        mvc.perform(support.signed(me, put("/api/me/favorites/" + second.getId()))).andExpect(status().isNoContent());

        mvc.perform(get("/api/me/posts").param("collection", "favorites").session(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(first.getId().toString()));

        mvc.perform(support.signed(me, delete("/api/me/favorites/" + first.getId())))
                .andExpect(status().isNoContent());
        mvc.perform(support.signed(me, delete("/api/me/favorites/" + first.getId())))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/me/posts").param("collection", "favorites").session(me))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(second.getId().toString()));
    }

    @Test
    void favoritesAreSeparatePerUserAndNeedAnExistingPostAndLogin() throws Exception {
        MockHttpSession me = support.registerAndLogin("bm-own");
        MockHttpSession other = support.registerAndLogin("bm-other");
        Post post = posts.save(foundPost("글"));

        mvc.perform(support.signed(me, put("/api/me/favorites/" + post.getId()))).andExpect(status().isNoContent());
        mvc.perform(get("/api/me/posts").param("collection", "favorites").session(other))
                .andExpect(jsonPath("$.length()").value(0));

        mvc.perform(support.signed(me, put("/api/me/favorites/999999"))).andExpect(status().isNotFound());
        mvc.perform(put("/api/me/favorites/" + post.getId())).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/me/posts").param("collection", "favorites")).andExpect(status().isUnauthorized());
    }

    @Test
    void deletingAPostRemovesItFromFavoritesAndRecentViews() throws Exception {
        MockHttpSession me = support.registerAndLogin("bm-del");
        Post post = posts.save(foundPost("지워질 글"));
        mvc.perform(support.signed(me, put("/api/me/favorites/" + post.getId()))).andExpect(status().isNoContent());
        mvc.perform(get("/api/posts/" + post.getId()).session(me)).andExpect(status().isOk());
        mvc.perform(get("/api/me/posts").param("collection", "recent").session(me))
                .andExpect(jsonPath("$.length()").value(1));

        posts.deleteById(post.getId());

        mvc.perform(get("/api/me/posts").param("collection", "favorites").session(me))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/me/posts").param("collection", "recent").session(me))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void openingAPostRecordsItAndViewingAgainMovesItToTheTop() throws Exception {
        MockHttpSession me = support.registerAndLogin("bm-recent");
        MockHttpSession other = support.registerAndLogin("bm-rec-o");
        Post first = posts.save(foundPost("첫 번째"));
        Post second = posts.save(foundPost("두 번째"));

        mvc.perform(get("/api/posts/" + first.getId()).session(me)).andExpect(status().isOk());
        mvc.perform(get("/api/posts/" + second.getId()).session(me)).andExpect(status().isOk());
        mvc.perform(get("/api/me/posts").param("collection", "recent").session(me))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(second.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(first.getId().toString()));

        mvc.perform(get("/api/posts/" + first.getId()).session(me)).andExpect(status().isOk());
        mvc.perform(get("/api/me/posts").param("collection", "recent").session(me))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(first.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(second.getId().toString()));

        mvc.perform(get("/api/me/posts").param("collection", "recent").session(other))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anonymousViewsWorkAndAreNotRecorded() throws Exception {
        Post post = posts.save(foundPost("공개 글"));
        long before = recents.count();

        mvc.perform(get("/api/posts/" + post.getId())).andExpect(status().isOk());

        assertThat(recents.count()).isEqualTo(before);
    }

    @Test
    void recentViewsExpireAfterThreeDaysAndArePurged() throws Exception {
        User me = support.register("bm-expire");
        MockHttpSession session = support.login("bm-expire");
        Post fresh = posts.save(foundPost("최근 글"));
        Post stale = posts.save(foundPost("오래된 글"));
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        recents.save(new RecentPostView(me.getId(), fresh, now.minusDays(2)));
        recents.save(new RecentPostView(me.getId(), stale, now.minusDays(4)));

        mvc.perform(get("/api/me/posts").param("collection", "recent").session(session))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(fresh.getId().toString()));

        assertThat(bookmarks.purgeExpired()).isGreaterThanOrEqualTo(1);
        assertThat(recents.findByUserIdAndPostId(me.getId(), stale.getId())).isEmpty();
        assertThat(recents.findByUserIdAndPostId(me.getId(), fresh.getId())).isPresent();
    }

    @Test
    void recordingKeepsOnlyTheMostRecentFifty() {
        User me = support.register("bm-cap");
        Post oldest = null;
        Post newest = null;
        for (int i = 0; i < 55; i++) {
            Post post = posts.save(foundPost("글 " + i));
            bookmarks.recordView(me.getId(), post);
            if (i == 0) oldest = post;
            newest = post;
        }

        var kept = recents.findByUserIdOrderByViewedAtDescIdDesc(me.getId());
        assertThat(kept).hasSize(50);
        assertThat(kept.getFirst().getPost().getId()).isEqualTo(newest.getId());
        assertThat(recents.findByUserIdAndPostId(me.getId(), oldest.getId())).isEmpty();
    }

    private Post foundPost(String title) {
        return new Post(PostType.FOUND, title, null, new BigDecimal("100"), new BigDecimal("200"),
                null, null, OffsetDateTime.parse("2026-11-19T05:00:00Z"), "https://example.com/found.png");
    }
}
