package com.jannetai.backend.society.office;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyProperties;
import com.jannetai.backend.society.community.NoticeService;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

/** Every few minutes: sends planned notices, and between 8 AM and 8 PM reminds the Society Admins of services. */
@Component
public class OfficeJob {

    private static final Logger log = LoggerFactory.getLogger(OfficeJob.class);

    private final SocietyRepository societyRepository;
    private final SocietyProperties properties;
    private final NoticeService notices;
    private final MachineService machines;
    private final SocietyAlerts alerts;

    public OfficeJob(SocietyRepository societyRepository, SocietyProperties properties, NoticeService notices,
                     MachineService machines, SocietyAlerts alerts) {
        this.societyRepository = societyRepository;
        this.properties = properties;
        this.notices = notices;
        this.machines = machines;
        this.alerts = alerts;
    }

    @Scheduled(fixedDelayString = "${app.society.office.interval-ms:300000}",
            initialDelayString = "${app.society.office.initial-delay-ms:120000}")
    public void runAll() {
        if (!properties.isConfigured()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        int hour = now.atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).getHour();
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                notices.sendDue(society.getSocietyId(), society.getName(), society.getDbName(), now);
                if (hour >= 8 && hour < 20) {
                    List<String> due = machines.remindersDue(society.getDbName(), GateRules.indianDate(now));
                    if (!due.isEmpty()) {
                        alerts.alertRoles(society.getSocietyId(), Set.of(SocietyRole.SOCIETY_ADMIN), null,
                                society.getName() + ": machines and services", String.join(". ", due) + ".");
                    }
                }
            } catch (RuntimeException ex) {
                log.error("Society {}: notices and reminders failed", society.getSlug(), ex);
            }
        }
    }
}
