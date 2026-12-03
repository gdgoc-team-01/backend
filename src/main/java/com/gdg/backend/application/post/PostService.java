package com.gdg.backend.application.post;

import com.gdg.backend.application.post.dto.PostRequest;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.chat.ChatRoomRepository;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostStatus;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.outbox.EmbeddingOutbox;
import com.gdg.backend.infra.outbox.EmbeddingOutboxRepository;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.post.PostImage;
import org.springframework.security.access.AccessDeniedException;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.context.ApplicationEventPublisher;

@Service
@RequiredArgsConstructor
public class PostService {

    private final PostRepository postRepository;
    private final EmbeddingOutboxRepository embeddingOutboxRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final UserRepository userRepository;
    private final ChatRoomRepository chatRoomRepository;

    @Transactional
    public Post create(Long authorId, PostRequest request, PostImage image) {
        Post post = new Post(authorId, request.type());
        edit(post, request, image);
        postRepository.save(post);
        requestEmbedding(post);
        return post;
    }

    public List<Post> list(PostType type, String zone, PostStatus status, Sort sort) {
        return postRepository.search(type, zone, status, sort);
    }

    /** 마이페이지 모음 중 작성·완료 기록에서 만드는 것. 관심 글과 최근 본 글은 PostBookmarkService가 맡는다. */
    public List<Post> mine(Long userId, String collection) {
        Sort newest = Sort.by(Sort.Direction.DESC, "createdAt", "id");
        if (collection == null) {
            throw new DomainException("collection을 입력해주세요.");
        }
        return switch (collection) {
            case "authored" -> postRepository.findByAuthorId(userId, newest);
            case "recovered" -> postRepository.findRecovered(userId, newest);
            case "returned" -> postRepository.findReturned(userId, newest);
            default -> throw new DomainException(
                    "collection은 favorites, authored, recent, recovered, returned 중 하나여야 합니다.");
        };
    }

    /** 작성자가 게시글을 완료 처리한다. 이미 완료된 글이면 아무것도 바꾸지 않는다. */
    @Transactional
    public void complete(Long id, Long authorId, PostType kind, Long counterpartId) {
        Post post = ownedPost(id, authorId);
        if (post.getType() != kind) {
            throw new DomainException("게시글 종류가 일치하지 않습니다.");
        }
        if (post.isCompleted()) {
            return;
        }
        if (counterpartId == null) {
            throw new DomainException(kind == PostType.LOST
                    ? "물건을 찾아준 사용자(finderId)를 입력해주세요." : "물건을 돌려받은 사용자(ownerId)를 입력해주세요.");
        }
        if (counterpartId.equals(authorId)) {
            throw new DomainException("본인을 상대방으로 지정할 수 없습니다.");
        }
        if (!userRepository.existsById(counterpartId)) {
            throw new NotFoundException("상대방 사용자를 찾을 수 없습니다.");
        }
        // 상대방은 이 글로 작성자와 대화한 사람이어야 한다. 아무 id나 넣어 완료 기록을 남기지 못하게 한다.
        if (!chatRoomRepository.existsByPostIdAndRequester_UserId(id, counterpartId)) {
            throw new DomainException("이 게시글로 대화한 사용자만 상대방으로 지정할 수 있습니다.");
        }
        post.complete(counterpartId, OffsetDateTime.now(ZoneOffset.UTC));
    }

    public Post get(Long id) {
        return postRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("게시글을 찾을 수 없습니다. id=" + id));
    }

    public PostImage image(Long id) {
        return postRepository.findWithImageById(id).map(Post::getImage)
                .orElseThrow(() -> new NotFoundException("이미지를 찾을 수 없습니다."));
    }

    @Transactional
    public Post update(Long id, Long authorId, PostRequest request, PostImage image) {
        Post post = ownedPost(id, authorId);
        requireEditable(post.getType(), post.getStatus(), request.type());
        edit(post, request, image);
        requestEmbedding(post);
        return post;
    }

    public void checkPhotoUpdateAllowed(Long id, Long authorId) {
        PostRepository.EditAccess access = postRepository.findEditAccessById(id)
                .orElseThrow(() -> new NotFoundException("게시글을 찾을 수 없습니다. id=" + id));
        requireAuthor(access.getAuthorId(), authorId);
        requireEditable(access.getType(), access.getStatus(), PostType.FOUND);
    }

    private static void requireEditable(PostType currentType, PostStatus status, PostType requestedType) {
        if (currentType != requestedType) {
            throw new DomainException("게시글 종류는 변경할 수 없습니다.");
        }
        if (status == PostStatus.RESOLVED) {
            throw new DomainException("완료된 게시글은 수정할 수 없습니다.");
        }
    }

    private void edit(Post post, PostRequest request, PostImage image) {
        post.edit(request.title(), request.zoneLabel(), request.locationX(), request.locationY(),
                request.description(), request.lastSeenAt(), request.noticedMissingAt(), request.foundAt(), image);
    }

    private Post ownedPost(Long id, Long authorId) {
        Post post = postRepository.findLockedById(id)
                .orElseThrow(() -> new NotFoundException("게시글을 찾을 수 없습니다. id=" + id));
        requireAuthor(post.getAuthorId(), authorId);
        return post;
    }

    private static void requireAuthor(Long postAuthorId, Long authorId) {
        if (!authorId.equals(postAuthorId)) {
            throw new AccessDeniedException("작성자만 게시글을 변경할 수 있습니다.");
        }
    }

    private void requestEmbedding(Post post) {
        EmbeddingOutbox outbox = embeddingOutboxRepository.save(new EmbeddingOutbox(post));
        eventPublisher.publishEvent(new EmbeddingRequested(outbox.getId()));
    }

    @Transactional
    public void delete(Long id, Long authorId) {
        postRepository.delete(ownedPost(id, authorId));
    }
}
