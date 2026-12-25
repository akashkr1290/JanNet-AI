package com.jannetai.backend.society;

import com.jannetai.backend.config.NotificationProperties;
import com.jannetai.backend.entity.Setting;
import com.jannetai.backend.entity.enums.SettingScope;
import com.jannetai.backend.repository.SettingRepository;
import com.jannetai.backend.service.notification.NotificationPreferenceKey;
import com.jannetai.backend.service.notification.PushGatewayClient;
import com.jannetai.backend.society.entity.SocietyRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SocietyAlertsTest {

    @Mock SocietyNotifier notifier;
    @Mock PushGatewayClient push;
    @Mock SettingRepository settings;

    NotificationProperties properties;
    SocietyAlerts alerts;

    @BeforeEach
    void setUp() {
        properties = new NotificationProperties();
        // Runs the push on the calling thread, so the test can check it.
        alerts = new SocietyAlerts(notifier, push, properties, settings, Runnable::run);
        when(settings.findByScopeAndScopeIdAndKey(eq(SettingScope.USER), anyLong(), anyString()))
                .thenReturn(Optional.empty());
    }

    private void pushOn() {
        properties.getPush().setEnabled(true);
        properties.getPush().setCredentialsPath("/run/secrets/firebase.json");
    }

    @Test
    void withoutPushConfiguredOnlyTheInAppMessageIsSaved() {
        alerts.alertUser(7L, "NagrikConnect Society", "Visitor at the gate");
        verify(notifier).notifyUser(7L, "Visitor at the gate");
        verify(push, never()).send(anyLong(), anyString(), anyString());
    }

    @Test
    void withPushConfiguredThePhoneGetsAPushToo() {
        pushOn();
        alerts.alertUser(7L, "Demo Greens: visitor", "Ravi (delivery) is at the gate for A-101");
        verify(notifier).notifyUser(7L, "Ravi (delivery) is at the gate for A-101");
        verify(push).send(7L, "Demo Greens: visitor", "Ravi (delivery) is at the gate for A-101");
    }

    @Test
    void personWhoTurnedPushOffGetsOnlyTheInAppMessage() {
        pushOn();
        when(settings.findByScopeAndScopeIdAndKey(SettingScope.USER, 7L, NotificationPreferenceKey.PUSH_ENABLED.key()))
                .thenReturn(Optional.of(Setting.builder().value("false").build()));
        alerts.alertUser(7L, "t", "m");
        verify(notifier).notifyUser(7L, "m");
        verify(push, never()).send(anyLong(), anyString(), anyString());
    }

    @Test
    void pushFailureNeverFailsTheAction() {
        pushOn();
        doThrow(new RuntimeException("FCM down")).when(push).send(anyLong(), anyString(), anyString());
        alerts.alertUser(7L, "t", "m");
        verify(notifier).notifyUser(7L, "m");
    }

    @Test
    void rolesAreAlertedOncePerPerson() {
        when(notifier.members(9L, EnumSet.of(SocietyRole.GUARD), 1L)).thenReturn(Set.of(2L, 3L));
        alerts.alertRoles(9L, EnumSet.of(SocietyRole.GUARD), 1L, "SOS", "SOS from A-101");
        verify(notifier).notifyUser(2L, "SOS from A-101");
        verify(notifier).notifyUser(3L, "SOS from A-101");
        verify(notifier, never()).notifyUser(eq(1L), anyString());
    }
}
