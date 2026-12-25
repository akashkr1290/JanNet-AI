package com.jannetai.backend.society;

import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Keeps proofs from staying longer than needed: deletes files that were left
 * behind when a request was decided, and proofs of requests nobody decided for
 * {@link #KEEP_DAYS} days (the person can add the proof again).
 */
@Component
public class ProofSweepJob {

    static final int KEEP_DAYS = 30;
    private static final Logger log = LoggerFactory.getLogger(ProofSweepJob.class);

    private final SocietyMembershipRepository membershipRepository;
    private final ProofMedia media;

    public ProofSweepJob(SocietyMembershipRepository membershipRepository, ProofMedia media) {
        this.membershipRepository = membershipRepository;
        this.media = media;
    }

    @Scheduled(fixedDelayString = "${app.society.proof.sweep-interval-ms:3600000}",
            initialDelayString = "${app.society.proof.sweep-interval-ms:3600000}")
    public void run() {
        int deleted = 0;
        for (SocietyMembership m : membershipRepository.findProofsToDelete(MembershipStatus.PENDING,
                LocalDateTime.now().minusDays(KEEP_DAYS))) {
            if (media.delete(m.getProofKey())) {
                deleted += membershipRepository.clearProofKey(m.getMembershipId(), m.getProofKey());
            }
        }
        if (deleted > 0) {
            log.info("{} resident proofs deleted", deleted);
        }
    }
}
