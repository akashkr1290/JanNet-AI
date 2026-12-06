package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyJdbc;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Gate clean-up for one society database:
 * <ul>
 *   <li>a visitor nobody answered for {@code no-answer-minutes} (30) becomes NO_ANSWER;</li>
 *   <li>visitor codes whose window is over become EXPIRED;</li>
 *   <li>after {@code retention-days} (90) the register rows, their photos, used
 *       or ended codes and resolved SOS alerts are deleted. A photo storage
 *       refuses to delete keeps its row until a later run succeeds.</li>
 * </ul>
 */
@Component
public class GateSweep {

    static final int PHOTOS_PER_RUN = 500;

    /** What one run did. */
    public record Result(int noAnswer, int expiredPasses, int photosDeleted, int entriesDeleted) {
    }

    private final SocietyJdbc societyJdbc;
    private final GateStore store;
    private final GateMedia media;
    private final int retentionDays;
    private final int noAnswerMinutes;

    public GateSweep(SocietyJdbc societyJdbc, GateStore store, GateMedia media,
                     @Value("${app.society.gate.retention-days:90}") int retentionDays,
                     @Value("${app.society.gate.no-answer-minutes:30}") int noAnswerMinutes) {
        if (retentionDays < 1) {
            throw new IllegalArgumentException("app.society.gate.retention-days must be at least 1");
        }
        if (noAnswerMinutes < 5) {
            throw new IllegalArgumentException("app.society.gate.no-answer-minutes must be at least 5");
        }
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.media = media;
        this.retentionDays = retentionDays;
        this.noAnswerMinutes = noAnswerMinutes;
    }

    public Result run(String dbName, LocalDateTime now) {
        NamedParameterJdbcTemplate db = societyJdbc.forDatabase(dbName);
        int noAnswer = store.markNoAnswer(db, now.minusMinutes(noAnswerMinutes), now);
        int expired = store.expirePasses(db, now);
        LocalDateTime cutoff = now.minusDays(retentionDays);
        int photos = 0;
        for (String key : store.photoKeysBefore(db, cutoff, PHOTOS_PER_RUN)) {
            if (media.delete(key)) {
                store.clearPhotoKey(db, key);
                photos++;
            }
        }
        int deleted = store.deleteBefore(db, cutoff);
        return new Result(noAnswer, expired, photos, deleted);
    }
}
