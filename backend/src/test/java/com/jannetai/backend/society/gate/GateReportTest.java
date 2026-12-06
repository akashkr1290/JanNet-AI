package com.jannetai.backend.society.gate;

import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The daily gate register PDF and its one-time links. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GateReportTest {

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    private GateReportService service(GateReportLinks links) {
        return new GateReportService(societyJdbc, store, new GateAccess(membershipRepository, userRepository),
                new GateReportPdf(), links);
    }

    @Test
    void pdfIsMadeForADayWithAndWithoutRows() {
        LocalDateTime in = LocalDateTime.of(2026, 12, 6, 4, 0);
        EntryRow row = new EntryRow(42L, "33333333-3333-3333-3333-333333333333", "DELIVERY", "Ravi", "9123456780", 1,
                "UP32AB1234", "BIKE", "Swiggy", "u", "A-101", GateStatus.LEFT, "RESIDENT", null, null, 5L, "Gopal",
                7L, "Asha", in, null, in, in.plusMinutes(10), null, in);
        byte[] pdf = new GateReportPdf().build("Demo Greens", LocalDate.of(2026, 12, 6), List.of(row), in);
        assertThat(new String(pdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(new GateReportPdf().build("Demo Greens", LocalDate.of(2026, 12, 6), List.of(), in)).isNotEmpty();
        assertThat(GateReportPdf.indian(in, java.time.format.DateTimeFormatter.ofPattern("HH:mm"))).isEqualTo("09:30");
        assertThat(GateReportPdf.letInBy(row)).isEqualTo("Flat: Asha");
    }

    @Test
    void linkWorksOnceAndOnlyForFiveMinutes() {
        GateReportLinks links = new GateReportLinks();
        Instant now = Instant.parse("2026-12-06T05:00:00Z");
        String token = links.issue("jn_soc_demo_greens", "Demo Greens", "demo_greens", LocalDate.of(2026, 12, 6), now);
        assertThat(token).hasSizeGreaterThan(40);
        assertThat(links.redeem(token, now.plusSeconds(60))).isPresent();
        assertThat(links.redeem(token, now.plusSeconds(61))).isEmpty();

        String late = links.issue("jn_soc_demo_greens", "Demo Greens", "demo_greens", LocalDate.of(2026, 12, 6), now);
        assertThat(links.redeem(late, now.plus(GateReportLinks.TTL))).isEmpty();
        assertThat(links.redeem("made-up", now)).isEmpty();
    }

    @Test
    void guardGetsALinkThatOpensTheRightSocietyAndDay() {
        enterAs(5L, SocietyRole.GUARD);
        GateReportLinks links = new GateReportLinks();
        GateReportService service = service(links);
        when(societyJdbc.forDatabase("jn_soc_demo_greens")).thenReturn(db);
        when(store.entriesBetween(eq(db), any(), any(), anyInt())).thenReturn(List.of());

        var link = service.link(LocalDate.of(2026, 12, 1));
        assertThat(link.path()).startsWith("/api/v1/public/society-reports/");
        assertThat(link.fileName()).isEqualTo("gate-register-demo-greens-2026-12-01.pdf");

        SocietyContext.clear(); // the link is opened without a login
        var report = service.open(link.path().substring(GateReportService.PUBLIC_PATH.length()));
        assertThat(report.fileName()).isEqualTo("gate-register-demo-greens-2026-12-01.pdf");
        verify(store).entriesBetween(db, LocalDateTime.of(2026, 11, 30, 18, 30), LocalDateTime.of(2026, 12, 1, 18, 30),
                GateService.REGISTER_LIMIT);
        assertThatThrownBy(() -> service.open(link.path().substring(GateReportService.PUBLIC_PATH.length())))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void residentsCannotDownloadTheRegister() {
        enterAs(7L, SocietyRole.OWNER);
        assertThatThrownBy(() -> service(new GateReportLinks()).link(null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void futureDaysAreRefused() {
        enterAs(1L, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> service(new GateReportLinks()).link(LocalDate.now().plusDays(3)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
