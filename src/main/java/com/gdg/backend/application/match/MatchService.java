package com.gdg.backend.application.match;

import com.gdg.backend.application.AiServerUnavailableException;
import com.gdg.backend.application.match.dto.FoundMatchCommand;
import com.gdg.backend.application.match.dto.LostMatchCommand;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostRepository;
import com.gdg.backend.domain.post.PostType;
import com.gdg.backend.infra.ai.AiServerClient;
import com.gdg.backend.infra.ai.dto.AiMatchResponse;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * 게시글 등록 전 AI 매칭. 입력은 저장되지 않은 초안이며, AI 서버가 돌려준 순위를 유지한 채
 * 반대 유형의 게시글만 후보로 돌려준다. 유사도 점수는 외부로 내보내지 않는다.
 */
@Service
@RequiredArgsConstructor
public class MatchService {

    static final int MAX_CANDIDATES = 20;

    private final ObjectProvider<AiServerClient> aiClient;
    private final PostRepository postRepository;

    public List<Post> matchLost(LostMatchCommand command) {
        AiMatchResponse response = call(client -> client.matchLost(command.toAiRequest()));
        return candidates(response, PostType.FOUND);
    }

    public List<Post> matchFound(FoundMatchCommand command) {
        AiMatchResponse response = call(client -> client.matchFound(command.toAiRequest()));
        return candidates(response, PostType.LOST);
    }

    private AiMatchResponse call(Function<AiServerClient, AiMatchResponse> request) {
        AiServerClient client = aiClient.getIfAvailable();
        if (client == null) {
            throw new AiServerUnavailableException("AI 매칭 서비스를 사용할 수 없습니다.");
        }
        try {
            return request.apply(client);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 413 || status == 415) {
                throw new DomainException("이미지를 처리할 수 없습니다. 다른 사진으로 시도해주세요.");
            }
            if (status == 422) {
                throw new DomainException("입력 정보를 확인해주세요.");
            }
            throw new AiServerUnavailableException("AI 매칭 서비스를 사용할 수 없습니다.", e);
        } catch (RestClientException e) {
            throw new AiServerUnavailableException("AI 매칭 서비스를 사용할 수 없습니다.", e);
        }
    }

    private List<Post> candidates(AiMatchResponse response, PostType wanted) {
        if (response == null || response.matches() == null) {
            throw new AiServerUnavailableException("AI 매칭 서비스가 올바르지 않은 응답을 반환했습니다.");
        }
        List<Long> ids = response.matches().stream()
                .filter(Objects::nonNull)
                .map(AiMatchResponse.Match::postId)
                .filter(Objects::nonNull)
                .distinct()
                .limit(MAX_CANDIDATES)
                .toList();
        Map<Long, Post> posts = postRepository.findAllById(ids).stream()
                .filter(post -> post.getType() == wanted && !post.isCompleted())
                .collect(Collectors.toMap(Post::getId, Function.identity()));
        return ids.stream().map(posts::get).filter(Objects::nonNull).toList();
    }
}
