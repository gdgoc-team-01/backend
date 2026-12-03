package com.gdg.backend;

import com.gdg.backend.application.NotFoundException;
import com.gdg.backend.application.chat.ChatRoomService;
import com.gdg.backend.application.chat.dto.OpenChatRoomResult;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.User;
import com.gdg.backend.domain.UserRepository;
import com.gdg.backend.domain.chat.ChatMessage;
import com.gdg.backend.domain.chat.ChatMessageRepository;
import com.gdg.backend.domain.chat.ChatRoomRepository;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("local")
@Transactional
class ChatRoomServiceTest {

    @Autowired private ChatRoomService sut;
    @Autowired private UserRepository users;
    @Autowired private PostRepository posts;
    @Autowired private ChatRoomRepository rooms;
    @Autowired private ChatMessageRepository messages;

    @Test
    void 채팅방을_생성한다() {
        var author = createUser("작성자");
        var requester = createUser("요청자");
        var post = createPost(author);

        var result = sut.openChatRoom(post.getId(), requester.getId());

        assertThat(result.isCreated()).isTrue();
        assertThat(result.getChatRoomSummary().getPostId()).isEqualTo(post.getId().toString());
        assertThat(result.getChatRoomSummary().getPostKind()).isEqualTo("lost");
        assertThat(result.getChatRoomSummary().getParticipantName()).isEqualTo(author.getNickname());
        assertThat(result.getChatRoomSummary().getParticipantId()).isEqualTo(author.getId().toString());
        assertThat(result.getChatRoomSummary().getLastMessage()).isEmpty();
        assertThat(result.getChatRoomSummary().getUnreadCount()).isZero();
    }

    @Test
    void 채팅방을_다시_열면_기존_방의_마지막_메시지와_안_읽은_수를_반환한다() {
        var author = createUser("작성자");
        var requester = createUser("요청자");
        var post = createPost(author);
        var first = sut.openChatRoom(post.getId(), requester.getId());
        var room = rooms.findById(Long.valueOf(first.getChatRoomSummary().getId())).orElseThrow();
        messages.save(new ChatMessage(room, requester.getId(), "우산을 찾으셨나요?", null));
        messages.save(new ChatMessage(room, author.getId(), "네", null));

        var result = sut.openChatRoom(post.getId(), requester.getId());

        assertThat(result.isCreated()).isFalse();
        assertThat(result.getChatRoomSummary().getId()).isEqualTo(first.getChatRoomSummary().getId());
        assertThat(result.getChatRoomSummary().getLastMessage()).isEqualTo("네");
        assertThat(result.getChatRoomSummary().getUnreadCount()).isOne();
    }

    @Test
    void 다른_사용자가_같은_게시글에_요청하면_별도의_채팅방을_생성한다() {
        var post = createPost(createUser("작성자"));
        var first = sut.openChatRoom(post.getId(), createUser("첫번째").getId());
        var other = createUser("두번째");

        var result = sut.openChatRoom(post.getId(), other.getId());

        assertThat(result.isCreated()).isTrue();
        assertThat(result.getChatRoomSummary().getId()).isNotEqualTo(first.getChatRoomSummary().getId());
    }

    @Test
    void 본인_게시글에_채팅을_요청하면_예외가_발생한다() {
        var author = createUser("작성자");
        var post = createPost(author);

        assertThatThrownBy(() -> sut.openChatRoom(post.getId(), author.getId()))
                .isInstanceOf(DomainException.class)
                .hasMessage("본인 게시글에는 채팅을 시작할 수 없습니다.");
    }

    @Test
    void 없는_게시글에_채팅을_요청하면_예외가_발생한다() {
        var requester = createUser("요청자");

        assertThatThrownBy(() -> sut.openChatRoom(Long.MAX_VALUE, requester.getId()))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("게시글을 찾을 수 없습니다.");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 동시에_같은_채팅방을_요청해도_방은_하나만_생성된다() throws Exception {
        var post = createPost(createUser("동시작성자"));
        var requester = createUser("동시요청자");
        var start = new CyclicBarrier(2);
        Callable<OpenChatRoomResult> getOrCreateChatRoom = () -> {
            start.await(5, TimeUnit.SECONDS);
            return sut.openChatRoom(post.getId(), requester.getId());
        };

        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(getOrCreateChatRoom);
            var second = executor.submit(getOrCreateChatRoom);
            var a = first.get(10, TimeUnit.SECONDS);
            var b = second.get(10, TimeUnit.SECONDS);

            assertThat(a.getChatRoomSummary().getId()).isEqualTo(b.getChatRoomSummary().getId());
            assertThat(a.isCreated()).isNotEqualTo(b.isCreated());
        }
    }

    @Test
    void 채팅_목록과_읽음_상태는_참여자별로_관리한다() {
        var author = createUser("글쓴이");
        var requester = createUser("문의자");
        var outsider = createUser("다른회원");
        var post = createPost(author);
        var result = sut.openChatRoom(post.getId(), requester.getId());
        var room = rooms.findById(Long.valueOf(result.getChatRoomSummary().getId())).orElseThrow();
        var first = messages.save(new ChatMessage(room, requester.getId(), "문의합니다", null));
        var second = messages.save(new ChatMessage(room, requester.getId(), null, "photo.jpg"));
        messages.save(new ChatMessage(room, author.getId(), "네", null));

        assertThat(sut.listRooms(author.getId())).singleElement().satisfies(summary -> {
            assertThat(summary.getParticipantName()).isEqualTo(requester.getNickname());
            assertThat(summary.getUnreadCount()).isEqualTo(2);
        });
        assertThat(sut.listRooms(outsider.getId())).isEmpty();
        assertThatThrownBy(() -> sut.markRead(room.getId(), outsider.getId(), first.getId()))
                .isInstanceOf(NotFoundException.class);

        sut.markRead(room.getId(), author.getId(), first.getId());
        assertThat(sut.listRooms(author.getId()).getFirst().getUnreadCount()).isOne();
        sut.markRead(room.getId(), author.getId(), second.getId());
        sut.markRead(room.getId(), author.getId(), first.getId());
        assertThat(sut.listRooms(author.getId()).getFirst().getUnreadCount()).isZero();
        assertThat(sut.listRooms(requester.getId())).singleElement().satisfies(summary -> {
            assertThat(summary.getParticipantName()).isEqualTo(author.getNickname());
            assertThat(summary.getUnreadCount()).isOne();
        });
    }

    private User createUser(String nickname) {
        return users.save(new User(nickname + "@example.com", nickname));
    }

    private Post createPost(User author) {
        var post = new Post(author.getId(), PostType.LOST);
        var now = OffsetDateTime.now();
        post.edit("우산", "zone1", new BigDecimal("100"), new BigDecimal("200"), "파란 우산", now, now, null, null);
        return posts.save(post);
    }
}
