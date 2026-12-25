package com.jannetai.backend.society;

import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/** Deletes staff invitations {@link #KEEP_DAYS} days after they ended: they hold a person's mobile number. */
@Component
public class InvitationSweepJob {

    static final int KEEP_DAYS = 30;
    private static final Logger log = LoggerFactory.getLogger(InvitationSweepJob.class);

    private final SocietyInvitationRepository invitationRepository;

    public InvitationSweepJob(SocietyInvitationRepository invitationRepository) {
        this.invitationRepository = invitationRepository;
    }

    @Scheduled(fixedDelayString = "${app.society.invitations.sweep-interval-ms:21600000}",
            initialDelayString = "${app.society.invitations.sweep-interval-ms:21600000}")
    public void run() {
        int deleted = invitationRepository.deleteEndedBefore(LocalDateTime.now().minusDays(KEEP_DAYS));
        if (deleted > 0) {
            log.info("{} old staff invitations deleted", deleted);
        }
    }
}
