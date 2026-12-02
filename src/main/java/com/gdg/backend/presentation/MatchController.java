package com.gdg.backend.presentation;

import com.gdg.backend.application.match.MatchService;
import com.gdg.backend.application.match.dto.FoundMatchCommand;
import com.gdg.backend.application.match.dto.LostMatchCommand;
import com.gdg.backend.application.match.dto.MapPoint;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostType;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * 게시글 등록 전 AI 매칭. 저장되지 않은 초안을 보내면 반대 유형의 후보 게시글을 유사도 순으로 돌려준다.
 * 응답에는 유사도 점수와 상세 좌표를 싣지 않고, 공개 게시글과 같은 형태(구역 단위)로만 내려준다.
 */
@RestController
@RequestMapping("/api/matches")
@RequiredArgsConstructor
public class MatchController {

    private final MatchService matches;
    private final ObjectMapper mapper;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    List<PostController.PostView> match(@ModelAttribute MatchForm form) {
        PostController.Times time = parseTime(form.time());
        MapPoint location = new MapPoint(form.locationX(), form.locationY());
        List<Post> candidates = switch (parseKind(form.kind())) {
            case LOST -> matches.matchLost(new LostMatchCommand(form.title(), form.description(),
                    time.lastSeenAt(), time.noticedMissingAt(), location));
            case FOUND -> matches.matchFound(new FoundMatchCommand(form.title(), form.description(),
                    form.image(), time.foundAt(), location));
        };
        return candidates.stream().map(PostController.PostView::from).toList();
    }

    private PostController.Times parseTime(String time) {
        if (time == null) {
            throw new DomainException("시간 정보를 입력해주세요.");
        }
        try {
            PostController.Times parsed = mapper.readValue(time, PostController.Times.class);
            if (parsed == null) {
                throw new DomainException("시간 정보를 입력해주세요.");
            }
            return parsed;
        } catch (JacksonException e) {
            throw new DomainException("time에 ISO 8601 시각을 담은 JSON 객체를 입력해주세요.");
        }
    }

    private static PostType parseKind(String kind) {
        if ("lost".equals(kind)) return PostType.LOST;
        if ("found".equals(kind)) return PostType.FOUND;
        throw new DomainException("kind는 lost 또는 found여야 합니다.");
    }

    public record MatchForm(String kind, String title, String description, String time,
                            BigDecimal locationX, BigDecimal locationY, MultipartFile image) {
    }
}
