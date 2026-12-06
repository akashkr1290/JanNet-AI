package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.EnumSet;

/**
 * Runs {@link HelpdeskSweep} in every ACTIVE society and tells the Society
 * Admins about escalations and residents about automatic closing. A society whose database
 * fails is logged and skipped, so one society cannot stop the others. Off
 * while society features are not configured.
 */
@Component
public class HelpdeskSweepJob {

    private static final Logger log = LoggerFactory.getLogger(HelpdeskSweepJob.class);

    private final SocietyRepository societyRepository;
    private final SocietyProperties properties;
    private final HelpdeskSweep sweep;
    private final SocietyNotifier notifier;

    public HelpdeskSweepJob(SocietyRepository societyRepository, SocietyProperties properties, HelpdeskSweep sweep,
                            SocietyNotifier notifier) {
        this.societyRepository = societyRepository;
        this.properties = properties;
        this.sweep = sweep;
        this.notifier = notifier;
    }

    @Scheduled(fixedDelayString = "${app.society.helpdesk.sweep-interval-ms:900000}",
            initialDelayString = "${app.society.helpdesk.sweep-interval-ms:900000}")
    public void runAll() {
        if (!properties.isConfigured()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                HelpdeskSweep.Result result = sweep.run(society.getDbName(), now);
                for (HelpdeskStore.ComplaintRow c : result.escalated()) {
                    notifier.notifyRoles(society.getSocietyId(), EnumSet.of(SocietyRole.SOCIETY_ADMIN), null,
                            society.getName() + ": " + HelpdeskRules.number(c.id()) + " at " + c.unitLabel()
                                    + " is past its time limit.");
                }
                for (HelpdeskStore.ComplaintRow c : result.autoClosed()) {
                    notifier.notifyUser(c.raisedByUserId(), society.getName() + ": " + HelpdeskRules.number(c.id())
                            + " was closed automatically because it was fixed and not answered.");
                }
                if (!result.escalated().isEmpty() || !result.autoClosed().isEmpty()) {
                    log.info("Society {} helpdesk: {} escalated, {} closed automatically", society.getSlug(),
                            result.escalated().size(), result.autoClosed().size());
                }
            } catch (RuntimeException ex) {
                log.error("Society {} helpdesk sweep failed", society.getSlug(), ex);
            }
        }
    }
}
