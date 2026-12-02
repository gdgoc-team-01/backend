package com.gdg.backend.presentation;

import com.gdg.backend.application.match.dto.FoundMatchCommand;
import com.gdg.backend.application.match.dto.LostMatchCommand;
import com.gdg.backend.application.match.dto.MapPoint;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.post.PostType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/** 매칭용 multipart 폼(게시글 초안)을 종류별 입력으로 바꾼다. 저장 없는 매칭과 시도 기록 API가 함께 쓴다. */
@Component
@RequiredArgsConstructor
class MatchDraftParser {

    private final ObjectMapper mapper;

    MatchDraft parse(MatchController.MatchForm form) {
        PostType kind = parseKind(form.kind());
        PostController.Times time = parseTime(form.time());
        MapPoint location = new MapPoint(form.locationX(), form.locationY());
        return switch (kind) {
            case LOST -> new MatchDraft(kind, new LostMatchCommand(form.title(), form.description(),
                    time.lastSeenAt(), time.noticedMissingAt(), location), null);
            case FOUND -> new MatchDraft(kind, null, new FoundMatchCommand(form.title(), form.description(),
                    form.image(), time.foundAt(), location));
        };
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

    /** kind에 해당하는 쪽만 채워진다. */
    record MatchDraft(PostType kind, LostMatchCommand lost, FoundMatchCommand found) {}
}
