package com.gdg.backend.domain.post;

import com.gdg.backend.domain.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/** 사용자가 최근에 본 게시글. 사용자·게시글 조합마다 한 줄이며 다시 보면 본 시각만 갱신한다. */
@Entity
@Table(name = "post_recent_views", uniqueConstraints = @UniqueConstraint(
        name = "uk_post_recent_views_user_post", columnNames = {"user_id", "post_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecentPostView extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "post_id", nullable = false, foreignKey = @ForeignKey(name = "fk_post_recent_views_post"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Post post;

    @Column(name = "viewed_at", nullable = false)
    private OffsetDateTime viewedAt;

    public RecentPostView(Long userId, Post post, OffsetDateTime viewedAt) {
        this.userId = userId;
        this.post = post;
        this.viewedAt = viewedAt;
    }

    public void touch(OffsetDateTime at) {
        this.viewedAt = at;
    }
}
