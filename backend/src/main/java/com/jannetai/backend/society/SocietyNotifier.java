package com.jannetai.backend.society;

import com.jannetai.backend.entity.Notification;
import com.jannetai.backend.entity.enums.DeliveryStatus;
import com.jannetai.backend.entity.enums.NotificationChannel;
import com.jannetai.backend.repository.NotificationRepository;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * In-app notifications for JanNet Society (the existing notification list in
 * the app, with no civic complaint attached). Messages carry only the society
 * name, the complaint number and the flat: never descriptions or phone numbers.
 * A failure is logged and never fails the action that caused it.
 */
@Component
public class SocietyNotifier {

    private static final Logger log = LoggerFactory.getLogger(SocietyNotifier.class);
    private static final int MAX_MESSAGE = 500;

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final SocietyMembershipRepository membershipRepository;

    public SocietyNotifier(NotificationRepository notificationRepository, UserRepository userRepository,
                           SocietyMembershipRepository membershipRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
    }

    /** Also shows a message on the person's phone; set by {@link SocietyAlerts}. */
    interface Phone {
        void push(Long userId, String title, String message);
    }

    private volatile Phone phone;

    void setPhone(Phone phone) {
        this.phone = phone;
    }

    /** One in-app notification for one person and, when possible, a push to their phone. */
    public void notifyUser(Long userId, String message) {
        save(userId, message);
        Phone to = phone;
        if (to != null) {
            to.push(userId, "MyNivjan", message);
        }
    }

    /** Only the in-app notification. */
    void save(Long userId, String message) {
        if (userId == null || message == null || message.isBlank()) {
            return;
        }
        try {
            userRepository.findById(userId).ifPresent(user -> notificationRepository.save(Notification.builder()
                    .user(user)
                    .channel(NotificationChannel.IN_APP)
                    .message(message.length() > MAX_MESSAGE ? message.substring(0, MAX_MESSAGE) : message)
                    .deliveryStatus(DeliveryStatus.DELIVERED)
                    .deliveryAttempts(1)
                    .build()));
        } catch (RuntimeException ex) {
            log.warn("Society notification for user {} was not saved: {}", userId, ex.getMessage());
        }
    }

    /**
     * Everyone in the society holding one of the roles (approved), except the
     * person who caused it.
     */
    public void notifyRoles(Long societyId, Collection<SocietyRole> roles, Long exceptUserId, String message) {
        members(societyId, roles, exceptUserId).forEach(id -> notifyUser(id, message));
    }

    /**
     * User ids of approved members holding one of the roles, except one person
     * (empty when they cannot be read; the failure is logged).
     */
    public Set<Long> members(Long societyId, Collection<SocietyRole> roles, Long exceptUserId) {
        Set<Long> people = new LinkedHashSet<>();
        try {
            for (SocietyMembership m : membershipRepository.findInSociety(societyId, MembershipStatus.APPROVED)) {
                if (roles.contains(m.getRole()) && !m.getUser().getUserId().equals(exceptUserId)) {
                    people.add(m.getUser().getUserId());
                }
            }
        } catch (RuntimeException ex) {
            log.warn("Society notification recipients for society {} not found: {}", societyId, ex.getMessage());
        }
        return people;
    }
}
