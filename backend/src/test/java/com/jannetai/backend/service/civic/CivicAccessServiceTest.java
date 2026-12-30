package com.jannetai.backend.service.civic;

import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessUpdateRequest;
import com.jannetai.backend.entity.Setting;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.entity.enums.SettingScope;
import com.jannetai.backend.repository.SettingRepository;
import com.jannetai.backend.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class CivicAccessServiceTest {

    @Mock private SettingRepository settings;
    @Mock private AuditService auditService;

    private final List<Setting> rows = new ArrayList<>();
    private final User admin = User.builder().userId(1L).role(Role.SUPER_ADMIN).fullName("A").build();
    private final User ravi = User.builder().userId(2L).role(Role.CITIZEN).fullName("Ravi").build();
    private final User sita = User.builder().userId(3L).role(Role.CITIZEN).fullName("Sita").build();
    private CivicAccessService service;

    @BeforeEach
    void setUp() {
        lenient().when(settings.findByScopeAndScopeIdIsNullAndKey(any(), anyString()))
                .thenAnswer(inv -> find(inv.getArgument(0), null, inv.getArgument(1)));
        lenient().when(settings.findByScopeAndScopeIdAndKey(any(), anyLong(), anyString()))
                .thenAnswer(inv -> find(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)));
        lenient().when(settings.save(any(Setting.class))).thenAnswer(inv -> {
            Setting s = inv.getArgument(0);
            if (!rows.contains(s)) {
                s.setSettingId((long) rows.size() + 1);
                rows.add(s);
            }
            return s;
        });
        lenient().doAnswer(inv -> rows.remove((Setting) inv.getArgument(0))).when(settings).delete(any(Setting.class));
        service = new CivicAccessService(settings, new BCryptPasswordEncoder(4), auditService);
    }

    private java.util.Optional<Setting> find(SettingScope scope, Long id, String key) {
        return rows.stream().filter(r -> r.getScope() == scope && Objects.equals(r.getScopeId(), id)
                && r.getKey().equals(key)).findFirst();
    }

    private void passcode(String value) {
        service.update(admin, new CivicAccessUpdateRequest(false, value));
    }

    @Test
    void closedUntilAnAdministratorSetsAPasscode() {
        assertThat(service.mine(ravi).open()).isFalse();
        assertThat(service.adminView().passcodeSet()).isFalse();
        assertThatThrownBy(() -> service.unlock(ravi, "anything")).hasMessageContaining("Wrong passcode");
    }

    @Test
    void thePasscodeOpensItForOneAccountOnly() {
        passcode("river-42");
        assertThatThrownBy(() -> service.unlock(ravi, "river-43")).isInstanceOf(ResponseStatusException.class);
        assertThat(service.unlock(ravi, " river-42 ").open()).isTrue();
        assertThat(service.mine(ravi).open()).isTrue();
        assertThat(service.mine(sita).open()).isFalse();
        assertThat(rows).noneMatch(r -> r.getValue().contains("river-42"));
    }

    @Test
    void aNewPasscodeClosesItAgainAndAnEmptyOneKeepsIt() {
        passcode("river-42");
        service.unlock(ravi, "river-42");
        passcode("");
        assertThat(service.mine(ravi).open()).isTrue();
        passcode("mountain-7");
        assertThat(service.mine(ravi).open()).isFalse();
        assertThatThrownBy(() -> passcode("abc")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fiveWrongTriesMakeTheAccountWait() {
        passcode("river-42");
        for (int i = 0; i < CivicAccessService.MAX_TRIES; i++) {
            assertThatThrownBy(() -> service.unlock(ravi, "wrong-1")).hasMessageContaining("Wrong passcode");
        }
        assertThatThrownBy(() -> service.unlock(ravi, "river-42")).hasMessageContaining("Too many wrong tries");
        assertThat(service.unlock(sita, "river-42").open()).isTrue();
    }

    @Test
    void openForEveryoneNeedsNoPasscode() {
        service.update(admin, new CivicAccessUpdateRequest(true, null));
        assertThat(service.mine(sita).open()).isTrue();
    }

    @Test
    void thePersonCanCloseItAgain() {
        passcode("river-42");
        service.unlock(ravi, "river-42");
        assertThat(service.lock(ravi).open()).isFalse();
        assertThat(service.mine(ravi).open()).isFalse();
        assertThat(service.unlock(ravi, "river-42").everyone()).isFalse();
    }

    @Test
    void thePasscodeOpensItForTwelveHoursOnly() {
        passcode("river-42");
        service.unlock(ravi, "river-42");
        Setting mine = rows.stream().filter(r -> r.getKey().equals(CivicAccessService.KEY_UNLOCKED)).findFirst().orElseThrow();
        String print = mine.getValue().substring(0, mine.getValue().indexOf(':'));
        mine.setValue(print + ":" + (System.currentTimeMillis() - 1));
        assertThat(service.mine(ravi).open()).isFalse();
        mine.setValue(print); // as saved before this rule
        assertThat(service.mine(ravi).open()).isFalse();
    }
}
