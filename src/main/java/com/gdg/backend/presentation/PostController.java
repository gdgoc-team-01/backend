package com.gdg.backend.presentation;

import com.gdg.backend.application.LoginService;
import com.gdg.backend.application.post.ImageMaskingService;
import com.gdg.backend.application.post.PostBookmarkService;
import com.gdg.backend.application.post.PostService;
import com.gdg.backend.application.post.dto.PostRequest;
import com.gdg.backend.config.SwaggerConfiguration;
import com.gdg.backend.domain.DomainException;
import com.gdg.backend.domain.common.ImageMediaType;
import com.gdg.backend.domain.post.Post;
import com.gdg.backend.domain.post.PostImage;
import com.gdg.backend.domain.post.PostStatus;
import com.gdg.backend.domain.post.PostType;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import java.beans.PropertyEditorSupport;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
@Tag(name = "Posts", description = "분실물 및 습득물 게시글 API")
public class PostController {
    private final PostService posts;
    private final ImageMaskingService masking;
    private final PostBookmarkService bookmarks;
    private final LoginService accounts;
    private final ObjectMapper mapper;

    /**
     * image 칸에 파일이 아닌 글자(빈 값, Swagger 예시값 "string" 등)가 오면 사진이 없는 것으로 본다.
     * 그대로 두면 글자를 파일로 바꾸지 못해 400이 나서 사진 없는 분실글도 등록할 수 없다.
     */
    @InitBinder
    void treatTextImageAsNoImage(WebDataBinder binder) {
        binder.registerCustomEditor(MultipartFile.class, "image", new PropertyEditorSupport() {
            @Override
            public void setAsText(String text) {
                setValue(null);
            }
        });
    }

    @GetMapping
    @Operation(summary = "게시글 목록 조회", description = "종류, 구역, 정렬 순서로 게시글을 필터링합니다.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 필터 또는 정렬 조건")
    })
    List<PostView> list(@RequestParam(required = false) String kind,
                        @RequestParam(required = false) String zoneLabel,
                        @RequestParam(required = false) String status,
                        @RequestParam(defaultValue = "newest") String sort) {
        if (zoneLabel != null && !zoneLabel.matches("zone[1-5]")) {
            throw new DomainException("올바른 구역을 선택해주세요.");
        }
        Sort.Direction direction = switch (sort) {
            case "newest" -> Sort.Direction.DESC;
            case "oldest" -> Sort.Direction.ASC;
            default -> throw new DomainException("정렬은 newest 또는 oldest를 사용해주세요.");
        };
        return posts.list(kind == null ? null : parseKind(kind), zoneLabel,
                        status == null ? null : parseStatus(status), Sort.by(direction, "createdAt", "id"))
                .stream().map(PostView::from).toList();
    }

    @PatchMapping("/{id}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void complete(@AuthenticationPrincipal OidcUser user, @PathVariable Long id,
                  @RequestBody CompleteRequest request) {
        PostType kind = parseKind(request.kind());
        String counterpart = kind == PostType.LOST ? request.finderId() : request.ownerId();
        posts.complete(id, accounts.getUser(user.getSubject()).getId(), kind, parseUserId(counterpart));
    }

    /** 로그인한 사용자가 상세를 열면 최근 본 글로 기록한다. 로그인하지 않아도 조회할 수 있다. */
    @GetMapping("/{id}")
    @Operation(summary = "게시글 상세 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "404", description = "게시글을 찾을 수 없음")
    })
    PostView get(@AuthenticationPrincipal OidcUser user, @PathVariable Long id) {
        Post post = posts.get(id);
        if (user != null) {
            bookmarks.recordView(accounts.getUser(user.getSubject()).getId(), post);
        }
        return PostView.from(post);
    }

    @GetMapping("/{id}/image")
    @Operation(summary = "게시글 이미지 조회")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "이미지 조회 성공"),
            @ApiResponse(responseCode = "404", description = "이미지를 찾을 수 없음")
    })
    ResponseEntity<byte[]> image(@PathVariable Long id) {
        PostImage image = posts.image(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.getMediaType()))
                .header("X-Content-Type-Options", "nosniff").body(image.getData());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "게시글 생성",
            description = "게시물 탭 직접 등록과 AI 매칭 후 등록에 공통으로 사용합니다. "
                    + "zoneLabel과 time은 생략할 수 있으며, 입력하지 않은 구역·시각은 저장하지 않습니다. "
                    + "분실물 시각을 입력하면 lastSeenAt과 noticedMissingAt을 함께 보내야 합니다.",
            security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "생성 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요")
    })
    PostView create(@AuthenticationPrincipal OidcUser user, @ModelAttribute PostForm form) throws IOException {
        Long authorId = accounts.getUser(user.getSubject()).getId();
        PostRequest request = request(form);
        // 마스킹은 느린 AI 호출이므로 트랜잭션 밖에서 먼저 처리한다.
        PostImage image = masking.forPost(request.type(), form.upload());
        return PostView.from(posts.create(authorId, request, image));
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "게시글 수정",
            description = "zoneLabel과 time은 선택 항목이며 생략하거나 빈 값으로 보내면 기존 구역·시각을 비웁니다.",
            security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "수정 성공"),
            @ApiResponse(responseCode = "400", description = "잘못된 요청"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "403", description = "게시글 작성자가 아님"),
            @ApiResponse(responseCode = "404", description = "게시글을 찾을 수 없음")
    })
    PostView update(@AuthenticationPrincipal OidcUser user, @PathVariable Long id,
                    @ModelAttribute PostForm form) throws IOException {
        Long authorId = accounts.getUser(user.getSubject()).getId();
        PostRequest request = request(form);
        if (request.type() == PostType.FOUND && form.image() != null) {
            posts.checkPhotoUpdateAllowed(id, authorId);
        }
        PostImage image = masking.forPost(request.type(), form.upload());
        return PostView.from(posts.update(id, authorId, request, image));
    }

    /**
     * 사진을 올릴 때 가려진 모습을 미리 보여 주기 위한 API. 저장하지 않고 가린 사진만 돌려준다.
     * 실제 공개되는 사진은 게시글 등록·수정 때 서버에서 다시 가려서 저장한다.
     */
    @PostMapping(value = "/images/mask", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ResponseEntity<byte[]> maskPreview(@RequestParam("image") MultipartFile image) throws IOException {
        if (image.isEmpty()) {
            throw new DomainException("이미지를 첨부해주세요.");
        }
        PostImage upload = new PostImage(image.getBytes());
        byte[] masked = masking.mask(upload.getData(), upload.getMediaType());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(ImageMediaType.detect(masked)))
                .header("X-Content-Type-Options", "nosniff").header("Cache-Control", "no-store").body(masked);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "게시글 삭제", security = @SecurityRequirement(name = SwaggerConfiguration.SESSION_AUTH))
    @ApiResponses({
            @ApiResponse(responseCode = "204", description = "삭제 성공"),
            @ApiResponse(responseCode = "401", description = "로그인 필요"),
            @ApiResponse(responseCode = "403", description = "게시글 작성자가 아님"),
            @ApiResponse(responseCode = "404", description = "게시글을 찾을 수 없음")
    })
    void delete(@AuthenticationPrincipal OidcUser user, @PathVariable Long id) {
        posts.delete(id, accounts.getUser(user.getSubject()).getId());
    }

    private PostRequest request(PostForm form) {
        PostType type = parseKind(form.kind());
        Times times;
        try {
            times = form.time() == null || form.time().isBlank()
                    ? new Times(null, null, null) : mapper.readValue(form.time(), Times.class);
        } catch (JacksonException e) {
            throw new DomainException("time에 ISO 8601 시각을 담은 JSON 객체를 입력해주세요.");
        }
        if (times == null) {
            throw new DomainException("time에 ISO 8601 시각을 담은 JSON 객체를 입력해주세요.");
        }
        return new PostRequest(type, form.title(), form.zoneLabel(), form.locationX(), form.locationY(),
                form.description(), times.lastSeenAt(), times.noticedMissingAt(), times.foundAt());
    }

    private static PostType parseKind(String kind) {
        if ("lost".equals(kind)) return PostType.LOST;
        if ("found".equals(kind)) return PostType.FOUND;
        throw new DomainException("kind는 lost 또는 found여야 합니다.");
    }

    private static PostStatus parseStatus(String status) {
        if ("incomplete".equals(status)) return PostStatus.OPEN;
        if ("completed".equals(status)) return PostStatus.RESOLVED;
        throw new DomainException("status는 incomplete 또는 completed여야 합니다.");
    }

    static String statusLabel(PostStatus status) {
        return status == PostStatus.RESOLVED ? "completed" : "incomplete";
    }

    private static Long parseUserId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(id.strip());
        } catch (NumberFormatException e) {
            throw new DomainException("사용자 ID 형식이 올바르지 않습니다.");
        }
    }

    /** 분실글은 finderId, 습득글은 ownerId만 사용한다. */
    public record CompleteRequest(String kind, String finderId, String ownerId) {}

    public record PostForm(String kind, String title,
                           @Schema(description = "선택 구역. 생략하거나 빈 문자열이면 구역 없음",
                                   requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                                   allowableValues = {"zone1", "zone2", "zone3", "zone4", "zone5"})
                           String zoneLabel,
                           @Schema(description = "지도 가로 좌표. locationY와 함께 입력", minimum = "0", maximum = "1252")
                           BigDecimal locationX,
                           @Schema(description = "지도 세로 좌표. locationX와 함께 입력", minimum = "0", maximum = "1298")
                           BigDecimal locationY,
                           String description,
                           @Schema(description = "선택 시각 JSON 문자열. 생략, 빈 문자열, {}는 시각 없음. "
                                   + "lost: lastSeenAt과 noticedMissingAt을 함께 입력(lastSeenAt ≤ noticedMissingAt). "
                                   + "found: foundAt 입력. 시각은 ISO 8601 형식",
                                   requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                                   example = "{\"foundAt\":\"2026-11-19T05:00:00Z\"}")
                           String time, MultipartFile image) {
        PostImage upload() throws IOException {
            return image == null ? null : new PostImage(image.getBytes());
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Times(OffsetDateTime lastSeenAt, OffsetDateTime noticedMissingAt, OffsetDateTime foundAt) {}

    record PostView(String id, String kind, String title,
                    @Schema(description = "구역. 입력하지 않으면 null") String zoneLabel, String description,
                    Instant createdAt,
                    @Schema(description = "입력된 시각. 입력하지 않으면 빈 객체({})") Times time, String imageUrl, String status) {
        static PostView from(Post post) {
            Times time = post.getType() == PostType.LOST
                    ? new Times(post.getLastSeenAt(), post.getNoticedMissingAt(), null)
                    : new Times(null, null, post.getFoundAt());
            String image = post.getImage() == null ? post.getImageUrl() : "/api/posts/" + post.getId() + "/image";
            return new PostView(post.getId().toString(), post.getType().name().toLowerCase(Locale.ROOT),
                    post.getItemName(), post.getZoneLabel(), post.getDescription(), post.getCreatedAt().toInstant(),
                    time, image, statusLabel(post.getStatus()));
        }
    }
}
