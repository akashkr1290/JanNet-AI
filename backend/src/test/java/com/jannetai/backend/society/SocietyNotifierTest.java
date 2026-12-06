package com.jannetai.backend.society;

import com.jannetai.backend.entity.Notification;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.NotificationChannel;
import com.jannetai.backend.repository.NotificationRepository;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocietyNotifierTest {

    @Mock NotificationRepository notificationRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyMembershipRepository membershipRepository;

    @Test
    void savesAnInAppNotificationWithoutACivicComplaint() {
        User user = new User();
        user.setUserId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));
        new SocietyNotifier(notificationRepository, userRepository, membershipRepository)
                .notifyUser(7L, "Demo Greens: HD-0042 is fixed.");
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(saved.capture());
        assertThat(saved.getValue().getChannel()).isEqualTo(NotificationChannel.IN_APP);
        assertThat(saved.getValue().getComplaint()).isNull();
        assertThat(saved.getValue().getMessage()).isEqualTo("Demo Greens: HD-0042 is fixed.");
    }

    @Test
    void rolesGetOneMessageEachButNotThePersonWhoActed() {
        User a = new User();
        a.setUserId(1L);
        User b = new User();
        b.setUserId(2L);
        when(membershipRepository.findInSociety(9L, MembershipStatus.APPROVED)).thenReturn(List.of(
                SocietyMembership.builder().role(SocietyRole.MAINTENANCE).user(a).build(),
                SocietyMembership.builder().role(SocietyRole.SOCIETY_ADMIN).user(a).build(),
                SocietyMembership.builder().role(SocietyRole.SOCIETY_ADMIN).user(b).build(),
                SocietyMembership.builder().role(SocietyRole.OWNER).user(new User()).build()));
        when(userRepository.findById(1L)).thenReturn(Optional.of(a));
        new SocietyNotifier(notificationRepository, userRepository, membershipRepository)
                .notifyRoles(9L, EnumSet.of(SocietyRole.MAINTENANCE, SocietyRole.SOCIETY_ADMIN), 2L, "new complaint");
        verify(notificationRepository, times(1)).save(any());
    }

    @Test
    void failureNeverBreaksTheAction() {
        when(userRepository.findById(7L)).thenThrow(new IllegalStateException("db down"));
        new SocietyNotifier(notificationRepository, userRepository, membershipRepository).notifyUser(7L, "x");
    }
}
