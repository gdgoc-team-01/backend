package com.gdg.backend.presentation;

import com.gdg.backend.application.match.MatchService;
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

/**
 * 게시글 등록 전 AI 매칭. 저장되지 않은 초안을 보내면 반대 유형의 후보 게시글을 유사도 순으로 돌려준다.
 * 응답에는 유사도 점수와 상세 좌표를 싣지 않고, 공개 게시글과 같은 형태(구역 단위)로만 내려준다.
 */
@RestController
@RequestMapping("/api/matches")
@RequiredArgsConstructor
public class MatchController {

    private final MatchService matches;
    private final MatchDraftParser drafts;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    List<PostController.PostView> match(@ModelAttribute MatchForm form) {
        MatchDraftParser.MatchDraft draft = drafts.parse(form);
        List<Post> candidates = draft.kind() == PostType.LOST
                ? matches.matchLost(draft.lost())
                : matches.matchFound(draft.found());
        return candidates.stream().map(PostController.PostView::from).toList();
    }

    /** zoneLabel은 시도 기록의 요약용이며 저장 없는 매칭에서는 쓰지 않는다. */
    public record MatchForm(String kind, String title, String description, String time,
                            BigDecimal locationX, BigDecimal locationY, MultipartFile image, String zoneLabel) {
    }
}
