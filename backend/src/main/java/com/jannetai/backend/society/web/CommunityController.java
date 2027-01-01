package com.jannetai.backend.society.web;

import com.jannetai.backend.society.community.CommunityService;
import com.jannetai.backend.society.community.NoticeService;
import com.jannetai.backend.society.community.dto.CommunityDtos.BoardSettings;
import com.jannetai.backend.society.community.dto.CommunityDtos.ComingRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.CommentRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.CommentResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.CreatePostRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.ModerateRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.PinRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostDetailResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.CountResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.FileLink;
import com.jannetai.backend.society.community.dto.CommunityDtos.SeenRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.ReviewResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.VoteRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

/** Inside the current society: the community board (notices, posts, polls, comments). */
@RestController
@RequestMapping("/api/v1/society/community")
@Tag(name = "Society community", description = "JanNet Society: notices, posts, polls and comments with an abuse/spam check")
public class CommunityController {

    private final CommunityService communityService;
    private final NoticeService noticeService;

    public CommunityController(CommunityService communityService, NoticeService noticeService) {
        this.noticeService = noticeService;
        this.communityService = communityService;
    }

    @Operation(summary = "The board: pinned first, then newest (kind=POST|POLL|NOTICE|EVENT, page from 0, 30 a page)")
    @GetMapping("/posts")
    public List<PostResponse> feed(@RequestParam(required = false) String kind,
                                   @RequestParam(required = false) Integer page) {
        return communityService.feed(kind, page);
    }

    @Operation(summary = "Post a notice or an event (Society Admin), a post or a poll")
    @PostMapping("/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostResponse create(@RequestBody CreatePostRequest request) {
        return communityService.create(request);
    }

    @GetMapping("/posts/{postId}")
    public PostDetailResponse detail(@PathVariable String postId) {
        return communityService.detail(postId);
    }

    @Operation(summary = "Author or Society Admin: delete")
    @DeleteMapping("/posts/{postId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String postId) {
        communityService.deletePost(postId);
    }

    @Operation(summary = "Vote in a poll (a later vote replaces the earlier one until the poll closes)")
    @PostMapping("/posts/{postId}/vote")
    public PostResponse vote(@PathVariable String postId, @RequestBody VoteRequest request) {
        return communityService.vote(postId, request.optionId());
    }

    @Operation(summary = "I will come to an event (coming=false takes it back)")
    @PostMapping("/posts/{postId}/coming")
    public PostResponse coming(@PathVariable String postId, @RequestBody(required = false) ComingRequest request) {
        return communityService.coming(postId, request == null ? null : request.coming());
    }

    @PostMapping("/posts/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse comment(@PathVariable String postId, @RequestBody CommentRequest request) {
        return communityService.comment(postId, request.body());
    }

    @Operation(summary = "Society Admin: pin or unpin")
    @PostMapping("/posts/{postId}/pin")
    public PostResponse pin(@PathVariable String postId, @RequestBody(required = false) PinRequest request) {
        return communityService.pin(postId, request == null ? null : request.pinned());
    }

    @Operation(summary = "Society Admin: APPROVE a held post or HIDE a post")
    @PostMapping("/posts/{postId}/moderate")
    public PostResponse moderatePost(@PathVariable String postId, @RequestBody ModerateRequest request) {
        return communityService.moderatePost(postId, request.action());
    }

    @Operation(summary = "Author or Society Admin: delete a comment")
    @DeleteMapping("/comments/{commentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteComment(@PathVariable String commentId) {
        communityService.deleteComment(commentId);
    }

    @Operation(summary = "Society Admin: APPROVE a held comment or HIDE a comment")
    @PostMapping("/comments/{commentId}/moderate")
    public CommentResponse moderateComment(@PathVariable String commentId, @RequestBody ModerateRequest request) {
        return communityService.moderateComment(commentId, request.action());
    }

    @Operation(summary = "Society Admin: a notice for everybody or for some people, now or later, with a PDF or photo")
    @PostMapping(value = "/notices", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PostResponse notice(@RequestParam String title, @RequestParam String body,
                               @RequestParam(defaultValue = "ALL") String audience,
                               @RequestParam(required = false) String unitIds,
                               @RequestParam(defaultValue = "false") boolean urgent,
                               @RequestParam(required = false)
                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime sendAt,
                               @RequestPart(value = "file", required = false) MultipartFile file) {
        return noticeService.create(title, body, audience, unitIds, urgent, sendAt, file);
    }

    @Operation(summary = "I have opened these notices")
    @PostMapping("/notices/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@RequestBody SeenRequest request) {
        noticeService.seen(request.postIds());
    }

    @Operation(summary = "Society Admin: tell everybody who has not opened it, once in 24 hours")
    @PostMapping("/notices/{postId}/remind")
    public CountResponse remind(@PathVariable String postId) {
        return new CountResponse(noticeService.remind(postId));
    }

    @Operation(summary = "Link to the PDF or photo of a notice, for a few minutes")
    @PostMapping("/notices/{postId}/file")
    public FileLink file(@PathVariable String postId) {
        return new FileLink(noticeService.file(postId));
    }

    @GetMapping("/settings")
    public BoardSettings settings() {
        return communityService.settings();
    }

    @Operation(summary = "Society Admin: approve every post first, polls by residents")
    @PutMapping("/settings")
    public BoardSettings changeSettings(@Valid @RequestBody BoardSettings request) {
        return communityService.changeSettings(request);
    }

    @Operation(summary = "Society Admin: posts and comments that wait for approval")
    @GetMapping("/review")
    public ReviewResponse review() {
        return communityService.review();
    }
}
