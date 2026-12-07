package com.jannetai.backend.society.community.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for the community board (Section 5). */
public final class CommunityDtos {

    private CommunityDtos() {
    }

    /**
     * kind: POST, POLL or NOTICE (Society Admin only). title: required for POLL (the question) and NOTICE.
     * options: 2 to 6 for a POLL. closesAt: when a POLL stops taking votes (default 3 days, 1 hour to 30 days).
     */
    public record CreatePostRequest(String kind, String title, String body, List<String> options, LocalDateTime closesAt) {
    }

    public record VoteRequest(Long optionId) {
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

    public record PostResponse(String postId, String kind, String title, String body, String authorName,
                               String authorUnitLabel, String status, String moderationNote, boolean pinned,
                               LocalDateTime createdAt, LocalDateTime pollClosesAt, boolean pollOpen,
                               List<OptionResponse> options, int totalVotes, Long myOptionId, int commentCount,
                               boolean mine, boolean canDelete, boolean canPin, boolean canModerate) {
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
