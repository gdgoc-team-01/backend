package com.gdg.backend;

import static org.assertj.core.api.Assertions.assertThat;

import com.gdg.backend.application.notification.MatchNotificationService;
import com.gdg.backend.application.post.EmbeddingResultRecorder;
import com.gdg.backend.application.post.PostEmbeddingStore;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.notification.Notification;
import com.gdg.backend.domain.notification.NotificationRepository;
import com.gdg.backend.domain.notification.NotificationSettings;
import com.gdg.backend.domain.notification.NotificationSettingsRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostCategory;
import com.gdg.backend.domain.post.PostImage;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.dto.AiEmbeddingResponse;
import com.gdg.backend.infra.outbox.EmbeddingOutbox;
import com.gdg.backend.infra.outbox.EmbeddingOutboxRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 카테고리가 정해진 새 글이 같은 카테고리의 반대 유형 글 작성자에게 알림을 만드는 규칙. */
@SpringBootTest(properties = "ai.server.base-url=http://localhost:9")
@ActiveProfiles("local")
class MatchNotificationTest {

    private static final OffsetDateTime FOUND_AT = OffsetDateTime.parse("2026-11-19T05:00:00Z");

    @Autowired MatchNotificationService service;
    @Autowired EmbeddingResultRecorder recorder;
    @Autowired UserRepository users;
    @Autowired PostRepository posts;
    @Autowired NotificationRepository notifications;
    @Autowired NotificationSettingsRepository settings;
    @Autowired EmbeddingOutboxRepository outbox;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        notifications.deleteAll();
        settings.deleteAll();
        posts.deleteAll();
    }

    @Test
    void newFoundPostNotifiesOpenLostAuthorsOfTheSameCategory() throws Exception {
        User wallet = user("mn-f-wallet");
        User bag = user("mn-f-bag");
        User finder = user("mn-f-finder");
        post(wallet, PostType.LOST, PostCategory.WALLET);
        post(bag, PostType.LOST, PostCategory.BAG);
        Post found = post(finder, PostType.FOUND, PostCategory.WALLET);

        assertThat(service.notifyMatches(found.getId())).isEqualTo(1);

        List<Notification> received = notificationsOf(wallet);
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().getPostId()).isEqualTo(found.getId());
        assertThat(received.getFirst().getTitle()).isEqualTo("새로운 매칭 게시글이 있어요");
        assertThat(received.getFirst().getDescription()).isEqualTo("등록하신 분실 글과 관련된 습득 게시글이 올라왔어요.");
        assertThat(received.getFirst().isRead()).isFalse();
        assertThat(notificationsOf(bag)).isEmpty();
        assertThat(notificationsOf(finder)).isEmpty();
    }

    @Test
    void newLostPostNotifiesOpenFoundAuthorsOfTheSameCategory() throws Exception {
        User finder = user("mn-l-finder");
        User owner = user("mn-l-owner");
        post(finder, PostType.FOUND, PostCategory.EARPHONES);
        Post lost = post(owner, PostType.LOST, PostCategory.EARPHONES);

        assertThat(service.notifyMatches(lost.getId())).isEqualTo(1);

        List<Notification> received = notificationsOf(finder);
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().getPostId()).isEqualTo(lost.getId());
        assertThat(received.getFirst().getDescription()).isEqualTo("등록하신 습득 글과 관련된 분실 게시글이 올라왔어요.");
        assertThat(notificationsOf(owner)).isEmpty();
    }

    @Test
    void sameTypePostsAreNeverNotified() throws Exception {
        User other = user("mn-same-o");
        User author = user("mn-same-a");
        post(other, PostType.LOST, PostCategory.CARD);
        Post lost = post(author, PostType.LOST, PostCategory.CARD);

        assertThat(service.notifyMatches(lost.getId())).isZero();

        assertThat(notificationsOf(other)).isEmpty();
    }

    @Test
    void otherCategoryOnlyMatchesOther() throws Exception {
        User lostOther = user("mn-o-lost-o");
        User lostWallet = user("mn-o-lost-w");
        User finder1 = user("mn-o-find-1");
        User finder2 = user("mn-o-find-2");
        post(lostOther, PostType.LOST, PostCategory.OTHER);
        post(lostWallet, PostType.LOST, PostCategory.WALLET);

        service.notifyMatches(post(finder1, PostType.FOUND, PostCategory.OTHER).getId());
        assertThat(notificationsOf(lostOther)).hasSize(1);
        assertThat(notificationsOf(lostWallet)).isEmpty();

        service.notifyMatches(post(finder2, PostType.FOUND, PostCategory.WALLET).getId());
        assertThat(notificationsOf(lostWallet)).hasSize(1);
        assertThat(notificationsOf(lostOther)).hasSize(1);
    }

    @Test
    void ownCompletedAndMutedAuthorsAreSkippedAndEachAuthorGetsOneNotification() throws Exception {
        User author = user("mn-s-author");
        User completed = user("mn-s-done");
        User muted = user("mn-s-muted");
        User twice = user("mn-s-twice");
        post(author, PostType.LOST, PostCategory.KEY);
        Post done = post(completed, PostType.LOST, PostCategory.KEY);
        jdbc.update("update posts set status = 'RESOLVED' where id = ?", done.getId());
        post(muted, PostType.LOST, PostCategory.KEY);
        NotificationSettings off = new NotificationSettings(muted.getId());
        off.update(null, false, null);
        settings.save(off);
        post(twice, PostType.LOST, PostCategory.KEY);
        post(twice, PostType.LOST, PostCategory.KEY);
        Post found = post(author, PostType.FOUND, PostCategory.KEY);

        assertThat(service.notifyMatches(found.getId())).isEqualTo(1);

        assertThat(notificationsOf(twice)).hasSize(1);
        assertThat(notificationsOf(author)).isEmpty();
        assertThat(notificationsOf(completed)).isEmpty();
        assertThat(notificationsOf(muted)).isEmpty();
    }

    @Test
    void aPostNotifiesOnlyOnce() throws Exception {
        User first = user("mn-once-1");
        User later = user("mn-once-2");
        User finder = user("mn-once-f");
        post(first, PostType.LOST, PostCategory.UMBRELLA);
        Post found = post(finder, PostType.FOUND, PostCategory.UMBRELLA);

        assertThat(service.notifyMatches(found.getId())).isEqualTo(1);
        post(later, PostType.LOST, PostCategory.UMBRELLA);
        assertThat(service.notifyMatches(found.getId())).isZero();

        assertThat(notificationsOf(first)).hasSize(1);
        assertThat(notificationsOf(later)).isEmpty();
    }

    @Test
    void simultaneousCategoryEventsNotifyOnlyOnce() throws Exception {
        User owner = user("mn-sync-o");
        User finder = user("mn-sync-f");
        post(owner, PostType.LOST, PostCategory.WALLET);
        Long foundId = post(finder, PostType.FOUND, PostCategory.WALLET).getId();
        var start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                start.await();
                return service.notifyMatches(foundId);
            });
            var second = executor.submit(() -> {
                start.await();
                return service.notifyMatches(foundId);
            });
            start.countDown();

            assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
        }
        assertThat(notificationsOf(owner)).hasSize(1);
    }

    @Test
    void completedPostDoesNotSendAnAlertWhenItsCategoryArrives() throws Exception {
        User owner = user("mn-closed-o");
        User finder = user("mn-closed-f");
        post(owner, PostType.LOST, PostCategory.WALLET);
        Long foundId = post(finder, PostType.FOUND, PostCategory.WALLET).getId();
        jdbc.update("update posts set status = 'RESOLVED' where id = ?", foundId);

        assertThat(service.notifyMatches(foundId)).isZero();
        assertThat(notificationsOf(owner)).isEmpty();
    }

    @Test
    void missingPostOrPostWithoutAuthorDoesNothing() {
        Post withoutAuthor = posts.save(new Post(PostType.FOUND, "지갑", null, new BigDecimal("100"),
                new BigDecimal("200"), null, null, FOUND_AT, "https://example.com/found.png"));

        assertThat(service.notifyMatches(999_999L)).isZero();
        assertThat(service.notifyMatches(withoutAuthor.getId())).isZero();
        assertThat(notifications.count()).isZero();
    }

    @Test
    void recordingTheCategoryNotifiesAfterCommitAndEditsDoNotRepeatIt() throws Exception {
        User lostAuthor = user("mn-e-lost");
        User finder = user("mn-e-find");
        post(lostAuthor, PostType.LOST, PostCategory.WALLET);
        Post found = post(finder, PostType.FOUND, PostCategory.OTHER);
        Long first = outbox.save(new EmbeddingOutbox(found)).getId();

        recorder.record(first, found.getId(), new AiEmbeddingResponse(vector(), "WALLET"));

        assertThat(posts.findById(found.getId()).orElseThrow().getCategory()).isEqualTo(PostCategory.WALLET);
        assertThat(notificationsOf(lostAuthor)).hasSize(1);
        assertThat(notificationsOf(lostAuthor).getFirst().getPostId()).isEqualTo(found.getId());

        Long second = outbox.save(new EmbeddingOutbox(found)).getId();
        recorder.record(second, found.getId(), new AiEmbeddingResponse(vector(), "WALLET"));

        assertThat(notificationsOf(lostAuthor)).hasSize(1);
    }

    private User user(String nickname) {
        return users.save(new User(nickname + "@example.com", nickname));
    }

    private List<Notification> notificationsOf(User user) {
        return notifications.findByUserIdOrderByCreatedAtDescIdDesc(user.getId());
    }

    private Post post(User author, PostType type, PostCategory category) throws Exception {
        Post post = new Post(author.getId(), type);
        if (type == PostType.LOST) {
            post.edit("지갑", "zone1", new BigDecimal("10"), new BigDecimal("20"), "검정 지갑",
                    FOUND_AT.minusHours(2), FOUND_AT.minusHours(1), null, null);
        } else {
            post.edit("지갑", "zone1", new BigDecimal("10"), new BigDecimal("20"), null, null, null, FOUND_AT,
                    new PostImage(png()));
        }
        post.assignCategory(category);
        return posts.save(post);
    }

    private static byte[] png() throws Exception {
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB), "png", buffer);
        return buffer.toByteArray();
    }

    private static List<Double> vector() {
        return new ArrayList<>(Collections.nCopies(768, 0.25));
    }

    @TestConfiguration
    static class StoreConfiguration {
        @Bean
        @Primary
        PostEmbeddingStore noopStore() {
            return (postId, embedding) -> { };
        }
    }
}
