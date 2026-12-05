package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.storage.StoredObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.COMPLAINT;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.ME;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.enterAs;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Workers: only their own jobs; start; mark fixed with an after photo. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HelpdeskWorkerServiceTest {

    static final long WORKER = 55L;

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock HelpdeskStore store;
    @Mock HelpdeskMedia media;
    @Mock HelpdeskCategorizer categorizer;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyNotifier notifier;

    HelpdeskService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new HelpdeskService(societyJdbc, store, media, categorizer, membershipRepository, userRepository,
                notifier);
        when(societyJdbc.current()).thenReturn(db);
        when(societyJdbc.inTransaction(any())).thenAnswer(inv ->
                ((Function<NamedParameterJdbcTemplate, Object>) inv.getArgument(0)).apply(db));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    @Test
    void onlyWorkersHaveJobs() {
        enterAs(ME, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.jobs(null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void anotherWorkersJobIsNotFound() {
        enterAs(56L, SocietyRole.WORKER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.ASSIGNED, ME, WORKER)));
        assertThatThrownBy(() -> service.start(COMPLAINT))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void workerStartsAnAssignedJob() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.ASSIGNED, ME, WORKER)));
        service.start(COMPLAINT);
        verify(store).insertEvent(eq(db), eq(42L), eq(WORKER), eq("WORKER"), eq("STARTED"),
                eq(HelpdeskStatus.ASSIGNED), eq(HelpdeskStatus.IN_PROGRESS), eq(null), any());
    }

    @Test
    void fixedNeedsAnAfterPhoto() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.IN_PROGRESS, ME, WORKER)));
        when(media.validate(any(), eq(true))).thenThrow(new IllegalArgumentException("Add at least one photo"));
        assertThatThrownBy(() -> service.resolve(COMPLAINT, "done", List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Add at least one photo");
        verify(store, never()).update(any(), anyLong(), any(), anyString(), any());
    }

    @Test
    void fixedStoresAfterPhotosAndNote() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.IN_PROGRESS, ME, WORKER)));
        MultipartFile photo = new MockMultipartFile("photos", "after.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(media.validate(any(), eq(true))).thenReturn(List.of(photo));
        StoredObject stored = new StoredObject("society/soc-public-id/helpdesk/x/after.jpg", "image/jpeg", 3);
        when(media.store(photo, "soc-public-id", COMPLAINT)).thenReturn(stored);

        service.resolve(COMPLAINT, "  Washer changed  ", List.of(photo));

        verify(store).insertMedia(eq(db), eq(42L), eq("AFTER"), eq(stored), eq(WORKER), any());
        verify(store).insertEvent(eq(db), eq(42L), eq(WORKER), eq("WORKER"), eq("RESOLVED"),
                eq(HelpdeskStatus.IN_PROGRESS), eq(HelpdeskStatus.RESOLVED), eq("Washer changed"), any());
        verify(notifier).notifyUser(ME,
                "Demo Greens: HD-0042 is fixed. Please check it and close it, or reopen it if it is not fixed.");
    }

    @Test
    void resolvedJobCannotBeResolvedAgain() {
        enterAs(WORKER, SocietyRole.WORKER);
        when(store.findByPublicId(db, COMPLAINT)).thenReturn(Optional.of(row(HelpdeskStatus.RESOLVED, ME, WORKER)));
        assertThatThrownBy(() -> service.resolve(COMPLAINT, null, List.of()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }
}
