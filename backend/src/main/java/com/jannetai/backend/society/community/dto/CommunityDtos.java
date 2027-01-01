package com.jannetai.backend.society.community.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for the community board (Section 5). */
public final class CommunityDtos {

    private CommunityDtos() {
    }

    /**
     * kind: POST, POLL, NOTICE or EVENT (the last two by the Society Admin only). title: required except for POST.
     * options: 2 to 6 for a POLL. closesAt: when a POLL stops taking votes (default 3 days, 1 hour to 30 days).
     * eventAt: when an EVENT starts (within a year). eventPlace: optional.
     */
    public record CreatePostRequest(String kind, String title, String body, List<String> options, LocalDateTime closesAt,
                                    LocalDateTime eventAt, String eventPlace) {
    }

    public record VoteRequest(Long optionId) {
    }

    public record ComingRequest(Boolean coming) {
    }

    /**
     * approveEveryPost: posts and polls of members wait for the Society Admin. residentPolls: members may start polls
     * (the Society Admin always can).
     */
    public record BoardSettings(@NotNull Boolean approveEveryPost, @NotNull Boolean residentPolls) {
    }

    public record CommentRequest(String body) {
    }

    public record PinRequest(Boolean pinned) {
    }

    /** action: APPROVE (a held post or comment is shown) or HIDE. */
    public record ModerateRequest(String action) {
    }

    public record OptionResponse(long optionId, String label, int votes, int percent) {
    }

    /** Only for a NOTICE. audience, label, sendAt, people and seen: for the Society Admin. fileName: a PDF or photo is added. */
    public record NoticeResponse(boolean urgent, String fileName, String audience, String audienceLabel,
                                 LocalDateTime sendAt, int people, int seen) {
    }

    public record SeenRequest(List<String> postIds) {
    }

    public record CountResponse(int count) {
    }

    public record FileLink(String url) {
    }

    public record PostResponse(String postId, String kind, String title, String body, String authorName,
                               String authorUnitLabel, String status, String moderationNote, boolean pinned,
                               LocalDateTime createdAt, LocalDateTime pollClosesAt, boolean pollOpen,
                               List<OptionResponse> options, int totalVotes, Long myOptionId,
                               LocalDateTime eventAt, String eventPlace, int coming, boolean iCome, boolean eventOpen,
                               int commentCount,
                               boolean mine, boolean canDelete, boolean canPin, boolean canModerate,
                               NoticeResponse notice) {
    }

    public record CommentResponse(String commentId, String authorName, String authorUnitLabel, String body,
                                  String status, LocalDateTime createdAt, boolean mine, boolean canDelete,
                                  boolean canModerate) {
    }

    public record PostDetailResponse(PostResponse post, List<CommentResponse> comments) {
    }

    /** The Society Admin's review list: posts and comments held by the abuse/spam check. */
    public record ReviewResponse(List<PostResponse> posts, List<CommentResponse> comments) {
    }
}
