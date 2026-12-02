package com.gdg.backend.application.post;

import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostFavorite;
import com.gdg.backend.domain.post.PostFavoriteRepository;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.RecentPostView;
import com.gdg.backend.domain.post.RecentPostViewRepository;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 마이페이지의 관심 글과 최근 본 글. 최근 본 글은 {@value #RECENT_DAYS}일 동안, 사용자당 최대
 * {@value #MAX_RECENT}개까지만 보관한다.
 *
 * <p>같은 요청이 동시에 들어와 유니크 제약에 걸려도 이미 반영된 것으로 보고 넘어간다. 그래서
 * 이 서비스의 쓰기 메서드는 바깥 트랜잭션 없이 각 저장 호출이 따로 커밋된다.
 */
@Service
@RequiredArgsConstructor
public class PostBookmarkService {

    static final int RECENT_DAYS = 3;
    static final int MAX_RECENT = 50;
    private static final Duration RECENT_RETENTION = Duration.ofDays(RECENT_DAYS);

    private final PostRepository posts;
    private final PostFavoriteRepository favorites;
    private final RecentPostViewRepository recents;

    /** 이미 관심 글이면 아무것도 하지 않는다. */
    public void favorite(Long userId, Long postId) {
        Post post = posts.findById(postId)
                .orElseThrow(() -> new NotFoundException("게시글을 찾을 수 없습니다. id=" + postId));
        if (favorites.existsByUserIdAndPostId(userId, postId)) {
            return;
        }
        try {
            favorites.saveAndFlush(new PostFavorite(userId, post));
        } catch (DataIntegrityViolationException alreadyFavorited) {
            // 동시에 같은 요청이 먼저 저장됨
        }
    }

    /** 관심 글이 아니어도 오류 없이 넘어간다. */
    public void unfavorite(Long userId, Long postId) {
        favorites.remove(userId, postId);
    }

    public List<Post> favorites(Long userId) {
        return favorites.findPosts(userId);
    }

    public List<Post> recent(Long userId) {
        return recents.findPosts(userId, now().minus(RECENT_RETENTION));
    }

    /** 게시글 상세를 연 시각을 기록한다. 다시 열면 시각만 갱신하고, 오래되거나 넘치는 기록은 정리한다. */
    public void recordView(Long userId, Post post) {
        OffsetDateTime now = now();
        try {
            RecentPostView existing = recents.findByUserIdAndPostId(userId, post.getId()).orElse(null);
            if (existing != null) {
                existing.touch(now);
                recents.save(existing);
            } else {
                recents.saveAndFlush(new RecentPostView(userId, post, now));
            }
        } catch (DataIntegrityViolationException alreadyRecorded) {
            // 동시에 같은 기록이 먼저 저장됨
        }
        trim(userId, now);
    }

    /** 보관 기간이 지난 모든 사용자의 기록을 지우고 지운 개수를 돌려준다. */
    public int purgeExpired() {
        return recents.purgeBefore(now().minus(RECENT_RETENTION));
    }

    private void trim(Long userId, OffsetDateTime now) {
        OffsetDateTime cutoff = now.minus(RECENT_RETENTION);
        List<RecentPostView> views = recents.findByUserIdOrderByViewedAtDescIdDesc(userId);
        for (int i = 0; i < views.size(); i++) {
            if (i >= MAX_RECENT || views.get(i).getViewedAt().isBefore(cutoff)) {
                recents.delete(views.get(i));
            }
        }
    }

    private static OffsetDateTime now() {
        return OffsetDateTime.now(ZoneOffset.UTC);
    }
}
