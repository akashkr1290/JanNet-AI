package com.jannetai.backend.society.community;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** SQL for the community board (society migration V4). */
@Component
public class CommunityStore {

    public record PostRow(long id, String publicId, String kind, String title, String body, long authorUserId,
                          String authorName, String authorUnitLabel, String status, String moderationReason,
                          boolean pinned, LocalDateTime pollClosesAt, LocalDateTime eventAt, String eventPlace,
                          int commentCount, LocalDateTime createdAt) {
    }

    public record OptionRow(long id, long postId, int position, String label) {
    }

    public record CommentRow(long id, String publicId, long postId, long authorUserId, String authorName,
                             String authorUnitLabel, String body, String status, LocalDateTime createdAt) {
    }

    private static final RowMapper<PostRow> POST = (rs, i) -> new PostRow(rs.getLong("post_id"), rs.getString("public_id"),
            rs.getString("kind"), rs.getString("title"), rs.getString("body"), rs.getLong("author_user_id"),
            rs.getString("author_name"), rs.getString("author_unit_label"), rs.getString("status"),
            rs.getString("moderation_reason"), rs.getBoolean("pinned"), ts(rs, "poll_closes_at"),
            ts(rs, "event_at"), rs.getString("event_place"),
            rs.getInt("comment_count"), ts(rs, "created_at"));
    private static final String POST_SELECT = "SELECT post_id, public_id, kind, title, body, author_user_id, author_name, "
            + "author_unit_label, status, moderation_reason, pinned, poll_closes_at, event_at, event_place, comment_count, created_at "
            + "FROM community_posts ";

    private static final RowMapper<CommentRow> COMMENT = (rs, i) -> new CommentRow(rs.getLong("comment_id"),
            rs.getString("public_id"), rs.getLong("post_id"), rs.getLong("author_user_id"), rs.getString("author_name"),
            rs.getString("author_unit_label"), rs.getString("body"), rs.getString("status"), ts(rs, "created_at"));
    private static final String COMMENT_SELECT = "SELECT comment_id, public_id, post_id, author_user_id, author_name, "
            + "author_unit_label, body, status, created_at FROM community_comments ";

    public long insertPost(NamedParameterJdbcTemplate db, PostRow p) {
        KeyHolder key = new GeneratedKeyHolder();
        db.update("INSERT INTO community_posts (public_id, kind, title, body, author_user_id, author_name, "
                        + "author_unit_label, status, moderation_reason, pinned, poll_closes_at, event_at, event_place, "
                        + "created_at, updated_at) "
                        + "VALUES (:p, :k, :t, :b, :a, :an, :au, :s, :mr, :pin, :close, :event, :place, :at, :at)",
                new MapSqlParameterSource("p", p.publicId()).addValue("k", p.kind()).addValue("t", p.title())
                        .addValue("b", p.body()).addValue("a", p.authorUserId()).addValue("an", p.authorName())
                        .addValue("au", p.authorUnitLabel()).addValue("s", p.status())
                        .addValue("mr", p.moderationReason()).addValue("pin", p.pinned())
                        .addValue("close", p.pollClosesAt()).addValue("event", p.eventAt())
                        .addValue("place", p.eventPlace()).addValue("at", p.createdAt()),
                key, new String[]{"post_id"});
        return key.getKey().longValue();
    }

    public void insertOption(NamedParameterJdbcTemplate db, long postId, int position, String label) {
        db.update("INSERT INTO community_poll_options (post_id, position, label) VALUES (:p, :pos, :l)",
                new MapSqlParameterSource("p", postId).addValue("pos", position).addValue("l", label));
    }

    public Optional<PostRow> post(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(POST_SELECT + "WHERE public_id = :p", new MapSqlParameterSource("p", publicId), POST)
                .stream().findFirst();
    }

    /**
     * The feed: VISIBLE posts, plus HELD posts by this author (or every HELD post when held=true for the Society
     * Admin), pinned first then newest. kind may be null for all kinds.
     */
    public List<PostRow> feed(NamedParameterJdbcTemplate db, String kind, long viewerUserId, boolean allHeld,
                              int offset, int limit) {
        StringBuilder where = new StringBuilder("WHERE (status = 'VISIBLE' OR (status = 'HELD' AND ");
        where.append(allHeld ? "1 = 1" : "author_user_id = :viewer").append(")) ");
        MapSqlParameterSource args = new MapSqlParameterSource("viewer", viewerUserId);
        if (kind != null) {
            where.append("AND kind = :kind ");
            args.addValue("kind", kind);
        }
        return db.query(POST_SELECT + where + "ORDER BY pinned DESC, created_at DESC, post_id DESC LIMIT "
                + limit + " OFFSET " + offset, args, POST);
    }

    /** Only HELD posts (Society Admin's review list), oldest first. */
    public List<PostRow> held(NamedParameterJdbcTemplate db, int limit) {
        return db.query(POST_SELECT + "WHERE status = 'HELD' ORDER BY created_at LIMIT " + limit,
                new MapSqlParameterSource(), POST);
    }

    /** Changes a post when its status is one of the expected ones; false when it changed meanwhile. */
    public boolean updatePost(NamedParameterJdbcTemplate db, long postId, Collection<String> expected, String set,
                              MapSqlParameterSource args) {
        return db.update("UPDATE community_posts SET " + set + " WHERE post_id = :postId AND status IN (:expected)",
                args.addValue("postId", postId).addValue("expected", expected)) == 1;
    }

    public int postsByAuthorSince(NamedParameterJdbcTemplate db, long userId, LocalDateTime since) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE author_user_id = :u AND created_at >= :s",
                new MapSqlParameterSource("u", userId).addValue("s", since), Integer.class);
        return n == null ? 0 : n;
    }

    public Map<Long, List<OptionRow>> options(NamedParameterJdbcTemplate db, Collection<Long> postIds) {
        Map<Long, List<OptionRow>> out = new LinkedHashMap<>();
        if (postIds.isEmpty()) {
            return out;
        }
        db.query("SELECT option_id, post_id, position, label FROM community_poll_options WHERE post_id IN (:ids) "
                        + "ORDER BY post_id, position",
                new MapSqlParameterSource("ids", postIds),
                (rs, i) -> new OptionRow(rs.getLong("option_id"), rs.getLong("post_id"), rs.getInt("position"),
                        rs.getString("label")))
                .forEach(o -> out.computeIfAbsent(o.postId(), k -> new ArrayList<>()).add(o));
        return out;
    }

    /** Votes per option id. */
    public Map<Long, Integer> voteCounts(NamedParameterJdbcTemplate db, Collection<Long> postIds) {
        Map<Long, Integer> out = new HashMap<>();
        if (postIds.isEmpty()) {
            return out;
        }
        db.query("SELECT option_id, COUNT(*) AS n FROM community_votes WHERE post_id IN (:ids) GROUP BY option_id",
                new MapSqlParameterSource("ids", postIds), rs -> {
                    out.put(rs.getLong("option_id"), rs.getInt("n"));
                });
        return out;
    }

    /** This person's chosen option per poll id. */
    public Map<Long, Long> myVotes(NamedParameterJdbcTemplate db, Collection<Long> postIds, long userId) {
        Map<Long, Long> out = new HashMap<>();
        if (postIds.isEmpty()) {
            return out;
        }
        db.query("SELECT post_id, option_id FROM community_votes WHERE post_id IN (:ids) AND user_id = :u",
                new MapSqlParameterSource("ids", postIds).addValue("u", userId), rs -> {
                    out.put(rs.getLong("post_id"), rs.getLong("option_id"));
                });
        return out;
    }

    public void vote(NamedParameterJdbcTemplate db, long postId, long userId, long optionId) {
        db.update("INSERT INTO community_votes (post_id, user_id, option_id) VALUES (:p, :u, :o) "
                        + "ON DUPLICATE KEY UPDATE option_id = VALUES(option_id)",
                new MapSqlParameterSource("p", postId).addValue("u", userId).addValue("o", optionId));
    }

    /** How many members come, per event id. */
    public Map<Long, Integer> guestCounts(NamedParameterJdbcTemplate db, Collection<Long> postIds) {
        Map<Long, Integer> out = new HashMap<>();
        if (postIds.isEmpty()) {
            return out;
        }
        db.query("SELECT post_id, COUNT(*) AS n FROM community_event_guests WHERE post_id IN (:ids) GROUP BY post_id",
                new MapSqlParameterSource("ids", postIds), rs -> {
                    out.put(rs.getLong("post_id"), rs.getInt("n"));
                });
        return out;
    }

    /** The events among these that this person comes to. */
    public Set<Long> myEvents(NamedParameterJdbcTemplate db, Collection<Long> postIds, long userId) {
        return postIds.isEmpty() ? Set.of() : new HashSet<>(db.queryForList(
                "SELECT post_id FROM community_event_guests WHERE post_id IN (:ids) AND user_id = :u",
                new MapSqlParameterSource("ids", postIds).addValue("u", userId), Long.class));
    }

    public void setComing(NamedParameterJdbcTemplate db, long postId, long userId, boolean coming) {
        db.update(coming ? "INSERT IGNORE INTO community_event_guests (post_id, user_id) VALUES (:p, :u)"
                        : "DELETE FROM community_event_guests WHERE post_id = :p AND user_id = :u",
                new MapSqlParameterSource("p", postId).addValue("u", userId));
    }

    public void insertComment(NamedParameterJdbcTemplate db, CommentRow c) {
        db.update("INSERT INTO community_comments (public_id, post_id, author_user_id, author_name, author_unit_label, "
                        + "body, status, created_at) VALUES (:p, :post, :a, :an, :au, :b, :s, :at)",
                new MapSqlParameterSource("p", c.publicId()).addValue("post", c.postId()).addValue("a", c.authorUserId())
                        .addValue("an", c.authorName()).addValue("au", c.authorUnitLabel()).addValue("b", c.body())
                        .addValue("s", c.status()).addValue("at", c.createdAt()));
    }

    public Optional<CommentRow> comment(NamedParameterJdbcTemplate db, String publicId) {
        return db.query(COMMENT_SELECT + "WHERE public_id = :p", new MapSqlParameterSource("p", publicId), COMMENT)
                .stream().findFirst();
    }

    /** Comments of one post that are not DELETED, oldest first (at most 500). */
    public List<CommentRow> comments(NamedParameterJdbcTemplate db, long postId) {
        return db.query(COMMENT_SELECT + "WHERE post_id = :p AND status <> 'DELETED' ORDER BY created_at, comment_id LIMIT 500",
                new MapSqlParameterSource("p", postId), COMMENT);
    }

    public List<CommentRow> heldComments(NamedParameterJdbcTemplate db, int limit) {
        return db.query(COMMENT_SELECT + "WHERE status = 'HELD' ORDER BY created_at LIMIT " + limit,
                new MapSqlParameterSource(), COMMENT);
    }

    public boolean updateComment(NamedParameterJdbcTemplate db, long commentId, Collection<String> expected, String status) {
        return db.update("UPDATE community_comments SET status = :s WHERE comment_id = :id AND status IN (:expected)",
                new MapSqlParameterSource("s", status).addValue("id", commentId).addValue("expected", expected)) == 1;
    }

    public int commentsByAuthorSince(NamedParameterJdbcTemplate db, long userId, LocalDateTime since) {
        Integer n = db.queryForObject("SELECT COUNT(*) FROM community_comments WHERE author_user_id = :u AND created_at >= :s",
                new MapSqlParameterSource("u", userId).addValue("s", since), Integer.class);
        return n == null ? 0 : n;
    }

    /** Recounts the shown comments of a post (after a comment is added, hidden, approved or deleted). */
    public void refreshCommentCount(NamedParameterJdbcTemplate db, long postId) {
        db.update("UPDATE community_posts SET comment_count = (SELECT COUNT(*) FROM community_comments "
                + "WHERE post_id = :p AND status = 'VISIBLE') WHERE post_id = :p", new MapSqlParameterSource("p", postId));
    }

    /** Housekeeping: deleted or hidden posts are removed for good after the given time (comments and votes go with them). */
    public int purgeRemovedPostsBefore(NamedParameterJdbcTemplate db, LocalDateTime before) {
        return db.update("DELETE FROM community_posts WHERE status IN ('DELETED', 'HIDDEN') AND updated_at < :before LIMIT 1000",
                new MapSqlParameterSource("before", before));
    }

    static LocalDateTime ts(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toLocalDateTime();
    }
}
