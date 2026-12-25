package com.jannetai.backend.society.web;

import com.jannetai.backend.society.community.CommunityService;
import com.jannetai.backend.society.community.dto.CommunityDtos.BoardSettings;
import com.jannetai.backend.society.community.dto.CommunityDtos.ComingRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.CommentRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.CommentResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.CreatePostRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.ModerateRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.PinRequest;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostDetailResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.ReviewResponse;
import com.jannetai.backend.society.community.dto.CommunityDtos.VoteRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: the community board (notices, posts, polls, comments). */
@RestController
@RequestMapping("/api/v1/society/community")
@Tag(name = "Society community", description = "JanNet Society: notices, posts, polls and comments with an abuse/spam check")
public class CommunityController {

    private final CommunityService communityService;

    public CommunityController(CommunityService communityService) {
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
