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

    /** A notice for some people is shown to them and to its author. */
    private static final String FOR_ME = "(audience = 'ALL' OR author_user_id = :viewer OR EXISTS (SELECT 1 FROM "
            + "community_notice_people n WHERE n.post_id = community_posts.post_id AND n.user_id = :viewer)) ";

    /** people and seen are counted; 0 people: a notice from before the count existed. */
    public record NoticeRow(long postId, String audience, String label, boolean urgent, LocalDateTime sendAt,
                            LocalDateTime remindedAt, String fileKey, String fileName, int people, int seen) {
    }

    /** Is this notice for other people only? */
    public boolean hiddenFrom(NamedParameterJdbcTemplate db, long postId, long userId) {
        return db.queryForObject("SELECT COUNT(*) FROM community_posts WHERE post_id = :p AND " + FOR_ME,
                new MapSqlParameterSource("p", postId).addValue("viewer", userId), Integer.class) == 0;
    }

    public Map<Long, NoticeRow> notices(NamedParameterJdbcTemplate db, Collection<Long> postIds) {
        Map<Long, NoticeRow> out = new HashMap<>();
        if (postIds.isEmpty()) {
            return out;
        }
        db.query("SELECT p.post_id, p.audience, p.audience_label, p.urgent, p.send_at, p.reminded_at, p.file_key, "
                        + "p.file_name, (SELECT COUNT(*) FROM community_notice_people n WHERE n.post_id = p.post_id) AS people, "
                        + "(SELECT COUNT(*) FROM community_notice_people n WHERE n.post_id = p.post_id "
                        + "AND n.seen_at IS NOT NULL) AS seen FROM community_posts p WHERE p.post_id IN (:ids)",
                new MapSqlParameterSource("ids", postIds), rs -> {
                    out.put(rs.getLong("post_id"), new NoticeRow(rs.getLong("post_id"), rs.getString("audience"),
                            rs.getString("audience_label"), rs.getBoolean("urgent"), ts(rs, "send_at"),
                            ts(rs, "reminded_at"), rs.getString("file_key"), rs.getString("file_name"),
                            rs.getInt("people"), rs.getInt("seen")));
                });
        return out;
    }

    public void noticeFor(NamedParameterJdbcTemplate db, long postId, String audience, String units, String label,
                          boolean urgent, LocalDateTime sendAt, String fileKey, String fileName) {
        db.update("UPDATE community_posts SET audience = :a, audience_units = :u, audience_label = :l, urgent = :urgent, "
                        + "send_at = :at, file_key = :key, file_name = :name WHERE post_id = :p",
                new MapSqlParameterSource("p", postId).addValue("a", audience).addValue("u", units).addValue("l", label)
                        .addValue("urgent", urgent).addValue("at", sendAt).addValue("key", fileKey).addValue("name", fileName));
    }

    public void noticePeople(NamedParameterJdbcTemplate db, long postId, Collection<Long> userIds) {
        db.batchUpdate("INSERT IGNORE INTO community_notice_people (post_id, user_id) VALUES (:p, :u)",
                userIds.stream().map(u -> new MapSqlParameterSource("p", postId).addValue("u", u))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** The person opened these notices (only ones that were sent to them are counted). */
    public void seen(NamedParameterJdbcTemplate db, Collection<String> postIds, long userId, LocalDateTime now) {
        if (!postIds.isEmpty()) {
            db.update("UPDATE community_notice_people n JOIN community_posts p ON p.post_id = n.post_id SET n.seen_at = :now "
                            + "WHERE p.public_id IN (:ids) AND p.status = 'VISIBLE' AND n.user_id = :u AND n.seen_at IS NULL",
                    new MapSqlParameterSource("ids", postIds).addValue("u", userId).addValue("now", now));
        }
    }

    public List<Long> notSeen(NamedParameterJdbcTemplate db, long postId) {
        return db.queryForList("SELECT user_id FROM community_notice_people WHERE post_id = :p AND seen_at IS NULL",
                new MapSqlParameterSource("p", postId), Long.class);
    }

    /** True once in 24 hours. */
    public boolean remindedNow(NamedParameterJdbcTemplate db, long postId, LocalDateTime now) {
        return db.update("UPDATE community_posts SET reminded_at = :now WHERE post_id = :p AND status = 'VISIBLE' "
                        + "AND (reminded_at IS NULL OR reminded_at < :day)",
                new MapSqlParameterSource("p", postId).addValue("now", now).addValue("day", now.minusHours(24))) == 1;
    }

    /** Planned notices whose time has come: public id and the chosen units. */
    public Map<String, String> due(NamedParameterJdbcTemplate db, LocalDateTime now) {
        Map<String, String> out = new LinkedHashMap<>();
        db.query("SELECT public_id, audience_units FROM community_posts WHERE status = 'PLANNED' AND send_at <= :now "
                + "ORDER BY send_at LIMIT 50", new MapSqlParameterSource("now", now), rs -> {
            out.put(rs.getString("public_id"), rs.getString("audience_units"));
        });
        return out;
    }

    /** False when it was sent or deleted meanwhile. */
    public boolean publish(NamedParameterJdbcTemplate db, long postId, LocalDateTime now) {
        return db.update("UPDATE community_posts SET status = 'VISIBLE', created_at = :now WHERE post_id = :p "
                + "AND status = 'PLANNED'", new MapSqlParameterSource("p", postId).addValue("now", now)) == 1;
    }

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
     * The feed: VISIBLE posts the person may read, plus their own HELD posts, pinned first then newest. everything:
     * for the Society Admin also notices for other people and planned ones. kind may be null for all kinds.
     */
    public List<PostRow> feed(NamedParameterJdbcTemplate db, String kind, long viewerUserId, boolean everything,
                              int offset, int limit) {
        StringBuilder where = new StringBuilder("WHERE (status = 'VISIBLE' OR (status = 'HELD' AND ");
        where.append(everything ? "author_user_id = :viewer) OR status = 'PLANNED') " : "author_user_id = :viewer)) AND " + FOR_ME);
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
