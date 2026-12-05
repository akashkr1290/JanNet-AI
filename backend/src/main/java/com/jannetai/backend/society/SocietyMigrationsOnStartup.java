package com.jannetai.backend.society;

import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Rolls new society migrations out to every ACTIVE society database when the
 * backend starts, the same way Spring Boot's Flyway migrates the platform
 * database. A society whose migration fails is logged and skipped so one bad
 * database cannot stop the whole platform; its members get errors until it is
 * fixed. Off when society features are not configured, or with
 * {@code app.society.migrate-on-startup=false}.
 */
@Component
public class SocietyMigrationsOnStartup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SocietyMigrationsOnStartup.class);

    private final SocietyRepository societyRepository;
    private final SocietyProvisioner provisioner;
    private final SocietyProperties properties;
    private final boolean enabled;

    public SocietyMigrationsOnStartup(SocietyRepository societyRepository,
                                      SocietyProvisioner provisioner,
                                      SocietyProperties properties,
                                      @Value("${app.society.migrate-on-startup:true}") boolean enabled) {
        this.societyRepository = societyRepository;
        this.provisioner = provisioner;
        this.properties = properties;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled || !properties.isConfigured()) {
            return;
        }
        for (Society society : societyRepository.findByStatusOrderByNameAsc(SocietyStatus.ACTIVE)) {
            try {
                int applied = provisioner.migrate(society.getDbName());
                if (applied > 0) {
                    log.info("Society {}: applied {} migration(s)", society.getSlug(), applied);
                }
            } catch (RuntimeException ex) {
                log.error("Society {}: migration failed; members will see errors until it is fixed",
                        society.getSlug(), ex);
            }
        }
    }
}
