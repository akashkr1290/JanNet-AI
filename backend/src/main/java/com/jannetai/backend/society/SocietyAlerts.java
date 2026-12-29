package com.jannetai.backend.society;

import com.jannetai.backend.config.NotificationProperties;
import com.jannetai.backend.entity.Setting;
import com.jannetai.backend.entity.enums.SettingScope;
import com.jannetai.backend.repository.SettingRepository;
import com.jannetai.backend.service.notification.NotificationPreferenceKey;
import com.jannetai.backend.service.notification.PushGatewayClient;
import com.jannetai.backend.society.entity.SocietyRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.concurrent.Executor;

/**
 * JanNet Society messages with a title (a visitor waiting at the gate, an SOS):
 * the in-app notification from {@link SocietyNotifier} plus a phone push
 * through Firebase Cloud Messaging, sent on the notification pool so the
 * guard's request never waits for it.
 *
 * <p>Push goes out only when push is configured on the server
 * (app.notification.push.enabled and a credentials file, the same switch as
 * civic push) and the person has not turned push off in their notification
 * settings. A push failure is logged and never fails the action.
 */
@Component
public class SocietyAlerts {

    private static final Logger log = LoggerFactory.getLogger(SocietyAlerts.class);

    private final SocietyNotifier notifier;
    private final PushGatewayClient pushGatewayClient;
    private final NotificationProperties properties;
    private final SettingRepository settingRepository;
    private final Executor executor;

    public SocietyAlerts(SocietyNotifier notifier, PushGatewayClient pushGatewayClient,
                         NotificationProperties properties, SettingRepository settingRepository,
                         @Qualifier("notificationExecutor") Executor executor) {
        this.notifier = notifier;
        this.pushGatewayClient = pushGatewayClient;
        this.properties = properties;
        this.settingRepository = settingRepository;
        this.executor = executor;
        notifier.setPhone(this::push);
    }

    /** In-app notification and, when possible, a push to every device of the person. */
    public void alertUser(Long userId, String title, String message) {
        if (userId == null || message == null || message.isBlank()) {
            return;
        }
        notifier.save(userId, message);
        push(userId, title, message);
    }

    private void push(Long userId, String title, String message) {
        if (userId == null || message == null || message.isBlank() || !pushConfigured() || !pushWanted(userId)) {
            return;
        }
        try {
            executor.execute(() -> {
                try {
                    pushGatewayClient.send(userId, title, message);
                } catch (RuntimeException ex) {
                    log.warn("Society push to user {} failed: {}", userId, ex.getMessage());
                }
            });
        } catch (RuntimeException ex) {
            log.warn("Society push to user {} not queued: {}", userId, ex.getMessage());
        }
    }

    public void alertUsers(Collection<Long> userIds, String title, String message) {
        userIds.forEach(id -> alertUser(id, title, message));
    }

    /** Everyone approved in the society with one of the roles, except the person who caused it. */
    public void alertRoles(Long societyId, Collection<SocietyRole> roles, Long exceptUserId, String title, String message) {
        alertUsers(notifier.members(societyId, roles, exceptUserId), title, message);
    }

    boolean pushConfigured() {
        NotificationProperties.Push push = properties.getPush();
        return push.isEnabled() && push.getCredentialsPath() != null && !push.getCredentialsPath().isBlank();
    }

    private boolean pushWanted(Long userId) {
        try {
            return settingRepository.findByScopeAndScopeIdAndKey(SettingScope.USER, userId,
                            NotificationPreferenceKey.PUSH_ENABLED.key())
                    .map(Setting::getValue)
                    .map(Boolean::parseBoolean)
                    .orElse(true);
        } catch (RuntimeException ex) {
            log.warn("Push setting of user {} not read: {}", userId, ex.getMessage());
            return true;
        }
    }
}
