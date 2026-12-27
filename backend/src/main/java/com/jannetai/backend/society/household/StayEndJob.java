package com.jannetai.backend.society.household;

import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/** Ends the access of tenants (and their family) the day after the last day of the rent agreement. */
@Component
public class StayEndJob {

    private static final Logger log = LoggerFactory.getLogger(StayEndJob.class);

    private final SocietyMembershipRepository membershipRepository;
    private final HouseholdMoves moves;
    private final SocietyNotifier notifier;
    private final SocietyProperties properties;
    private final TransactionTemplate transaction;

    public StayEndJob(SocietyMembershipRepository membershipRepository, HouseholdMoves moves, SocietyNotifier notifier,
                      SocietyProperties properties, TransactionTemplate transaction) {
        this.membershipRepository = membershipRepository;
        this.moves = moves;
        this.notifier = notifier;
        this.properties = properties;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelayString = "${app.society.stays.sweep-interval-ms:900000}",
            initialDelayString = "${app.society.stays.sweep-interval-ms:900000}")
    public void run() {
        if (!properties.isConfigured()) {
            return;
        }
        for (SocietyMembership tenant : membershipRepository.findStaysEndedBefore(MembershipStatus.APPROVED,
                GateRules.indianDate(LocalDateTime.now()))) {
            try {
                List<SocietyMembership> left = transaction.execute(status -> moves.moveOut(tenant, null));
                tell(tenant, left == null ? List.of() : left);
            } catch (RuntimeException ex) {
                log.error("The stay of membership {} was not ended", tenant.getPublicId(), ex);
            }
        }
    }

    private void tell(SocietyMembership tenant, List<SocietyMembership> left) {
        String society = tenant.getSociety().getName();
        left.forEach(m -> notifier.notifyUser(m.getUser().getUserId(), society + ": the stay in " + m.getUnitLabel()
                + " ended on " + tenant.getStayUntil() + ". You no longer have access to this flat."));
        membershipRepository.findInSocietyForUnits(tenant.getSociety().getSocietyId(), MembershipStatus.APPROVED,
                        Set.of(tenant.getUnitPublicId())).stream()
                .filter(m -> m.getRole().isOwnerLike())
                .forEach(m -> notifier.notifyUser(m.getUser().getUserId(), society + ": the stay of "
                        + tenant.getUser().getFullName() + " in " + m.getUnitLabel()
                        + " ended. The gate asks you about visitors now."));
    }
}
