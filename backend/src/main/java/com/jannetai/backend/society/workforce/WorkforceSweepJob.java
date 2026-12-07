package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Runs {@link WorkforceSweep} in every ACTIVE society; one failing society is logged and skipped. */
@Component
public class WorkforceSweepJob {

    private static final Logger log = LoggerFactory.getLogger(WorkforceSweepJob.class);

    private final SocietyRepository societyRepository;
    private final SocietyProperties properties;
    private final WorkforceSweep sweep;

    public WorkforceSweepJob(SocietyRepository societyRepository, SocietyProperties properties, WorkforceSweep sweep) {
        this.societyRepository = societyRepository;
        this.properties = properties;
        this.sweep = sweep;
    }

    @Scheduled(fixedDelayString = "${app.society.housekeeping.interval-ms:600000}",
            initialDelayString = "${app.society.housekeeping.interval-ms:600000}")
    public void runAll() {
        if (!properties.isConfigured()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                WorkforceSweep.Result r = sweep.run(society.getDbName(), now);
                if (r.dutiesEnded() + r.visitsClosed() + r.locationsDeleted() + r.rowsDeleted() > 0) {
                    log.info("Society {} housekeeping: {} duties ended, {} daily help marked out, {} location points "
                                    + "and {} old rows deleted", society.getSlug(), r.dutiesEnded(), r.visitsClosed(),
                            r.locationsDeleted(), r.rowsDeleted());
                }
            } catch (RuntimeException ex) {
                log.error("Society {} housekeeping failed", society.getSlug(), ex);
            }
        }
    }
}
