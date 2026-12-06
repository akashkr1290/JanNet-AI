package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Runs {@link GateSweep} in every ACTIVE society. A society whose database
 * fails is logged and skipped, so one society cannot stop the others. Off
 * while society features are not configured.
 */
@Component
public class GateSweepJob {

    private static final Logger log = LoggerFactory.getLogger(GateSweepJob.class);

    private final SocietyRepository societyRepository;
    private final SocietyProperties properties;
    private final GateSweep sweep;

    public GateSweepJob(SocietyRepository societyRepository, SocietyProperties properties, GateSweep sweep) {
        this.societyRepository = societyRepository;
        this.properties = properties;
        this.sweep = sweep;
    }

    @Scheduled(fixedDelayString = "${app.society.gate.sweep-interval-ms:300000}",
            initialDelayString = "${app.society.gate.sweep-interval-ms:300000}")
    public void runAll() {
        if (!properties.isConfigured()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                GateSweep.Result r = sweep.run(society.getDbName(), now);
                if (r.noAnswer() + r.expiredPasses() + r.photosDeleted() + r.entriesDeleted() > 0) {
                    log.info("Society {} gate: {} not answered, {} codes expired, {} photos and {} rows deleted",
                            society.getSlug(), r.noAnswer(), r.expiredPasses(), r.photosDeleted(), r.entriesDeleted());
                }
            } catch (RuntimeException ex) {
                log.error("Society {} gate sweep failed", society.getSlug(), ex);
            }
        }
    }
}
