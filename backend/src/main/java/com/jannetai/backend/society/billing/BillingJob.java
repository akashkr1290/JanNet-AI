package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.billing.BillingStore.SettingsRow;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;

/**
 * "Create bills every month": once a month, from the chosen day on, makes the drafts and tells the Society Admin.
 * Nothing is sent to residents before the Society Admin confirms.
 */
@Component
public class BillingJob {

    private static final Logger log = LoggerFactory.getLogger(BillingJob.class);

    private final SocietyRepository societyRepository;
    private final SocietyProperties properties;
    private final SocietyJdbc societyJdbc;
    private final BillingStore store;
    private final SocietyAlerts alerts;

    public BillingJob(SocietyRepository societyRepository, SocietyProperties properties, SocietyJdbc societyJdbc,
                      BillingStore store, SocietyAlerts alerts) {
        this.societyRepository = societyRepository;
        this.properties = properties;
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.alerts = alerts;
    }

    @Scheduled(fixedDelayString = "${app.society.billing.interval-ms:3600000}",
            initialDelayString = "${app.society.billing.initial-delay-ms:300000}")
    public void runAll() {
        if (!properties.isConfigured()) {
            return;
        }
        LocalDate today = BillingRules.today();
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                int made = run(society.getDbName(), today);
                if (made > 0) {
                    String month = BillingRules.monthName(YearMonth.from(today).toString());
                    alerts.alertRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), null,
                            society.getName() + ": bills to check", society.getName() + ": " + made + " draft bills for "
                                    + month + " are ready. Check and send them.");
                }
            } catch (RuntimeException ex) {
                log.error("Society {}: monthly bills failed", society.getSlug(), ex);
            }
        }
    }

    /** Drafts made now; 0 when it is off, too early or already done this month. */
    public int run(String dbName, LocalDate today) {
        String period = YearMonth.from(today).toString();
        return societyJdbc.inTransaction(dbName, db -> {
            SettingsRow settings = store.settings(db, true);
            if (!settings.autoCreate() || today.getDayOfMonth() < settings.createDay()
                    || period.equals(settings.lastAutoPeriod())) {
                return 0;
            }
            int made = store.createDrafts(db, period);
            store.autoCreated(db, period);
            return made;
        });
    }
}
