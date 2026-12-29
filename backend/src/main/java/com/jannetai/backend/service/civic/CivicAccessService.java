package com.jannetai.backend.service.civic;

import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessAdminResponse;
import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessResponse;
import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessUpdateRequest;
import com.jannetai.backend.entity.Setting;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.SettingScope;
import com.jannetai.backend.repository.SettingRepository;
import com.jannetai.backend.service.AuditJson;
import com.jannetai.backend.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Civic side (public problems) shows "Coming soon" in the app until an
 * administrator opens it for everyone. Before that a person opens it for their
 * own account with the passcode.
 *
 * <p>Without any setting it is closed and no passcode works. The passcode is
 * stored as a bcrypt hash. An account that entered it keeps a fingerprint of
 * that hash, so a new passcode closes the Civic side again for everybody who
 * used the old one.
 *
 * <p>This decides what the app shows. It does not close the complaint API.
 */
@Service
@RequiredArgsConstructor
public class CivicAccessService {

    static final String KEY_OPEN = "civic_open";
    static final String KEY_PASSCODE = "civic_passcode_hash";
    static final String KEY_UNLOCKED = "civic_unlocked_with";
    static final int MIN_PASSCODE = 6;
    static final int MAX_TRIES = 5;
    static final long WAIT_MILLIS = 15 * 60_000L;

    private final SettingRepository settings;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    /** Wrong tries of each account. In memory: a restart only forgets them. */
    private final Map<Long, Tries> tries = new ConcurrentHashMap<>();

    private record Tries(int count, long until) {
    }

    @Transactional(readOnly = true)
    public CivicAccessResponse mine(User user) {
        return new CivicAccessResponse(openForEveryone() || unlocked(user));
    }

    @Transactional
    public CivicAccessResponse unlock(User user, String passcode) {
        if (openForEveryone()) {
            return new CivicAccessResponse(true);
        }
        long now = System.currentTimeMillis();
        tries.values().removeIf(t -> t.until() <= now);
        // Counted before the check, so requests sent at the same time cannot get extra tries.
        Tries mine = tries.merge(user.getUserId(), new Tries(1, now + WAIT_MILLIS),
                (old, first) -> new Tries(old.count() + 1, old.until()));
        if (mine.count() > MAX_TRIES) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong tries. Try again in 15 minutes");
        }
        String hash = platform(KEY_PASSCODE).orElse(null);
        if (hash == null || !passwordEncoder.matches(passcode.trim(), hash)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Wrong passcode");
        }
        tries.remove(user.getUserId());
        Setting row = settings.findByScopeAndScopeIdAndKey(SettingScope.USER, user.getUserId(), KEY_UNLOCKED)
                .orElseGet(() -> Setting.builder().scope(SettingScope.USER).scopeId(user.getUserId()).key(KEY_UNLOCKED).build());
        row.setValue(fingerprint(hash));
        row.setUpdatedBy(user);
        settings.save(row);
        return new CivicAccessResponse(true);
    }

    @Transactional(readOnly = true)
    public CivicAccessAdminResponse adminView() {
        return new CivicAccessAdminResponse(openForEveryone(), platform(KEY_PASSCODE).isPresent());
    }

    @Transactional
    public CivicAccessAdminResponse update(User admin, CivicAccessUpdateRequest request) {
        String passcode = request.newPasscode() == null ? "" : request.newPasscode().trim();
        if (!passcode.isEmpty() && passcode.length() < MIN_PASSCODE) {
            throw new IllegalArgumentException("The passcode needs at least 6 characters");
        }
        Setting open = savePlatform(admin, KEY_OPEN, String.valueOf(request.openForEveryone()));
        if (!passcode.isEmpty()) {
            savePlatform(admin, KEY_PASSCODE, passwordEncoder.encode(passcode));
        }
        auditService.record(admin, "CIVIC_ACCESS_UPDATED", "SETTING", open.getSettingId(),
                AuditJson.of("open_for_everyone", request.openForEveryone(), "new_passcode", !passcode.isEmpty()));
        return adminView();
    }

    private boolean openForEveryone() {
        return platform(KEY_OPEN).map(Boolean::parseBoolean).orElse(false);
    }

    private boolean unlocked(User user) {
        String hash = platform(KEY_PASSCODE).orElse(null);
        return hash != null && settings.findByScopeAndScopeIdAndKey(SettingScope.USER, user.getUserId(), KEY_UNLOCKED)
                .map(Setting::getValue).filter(fingerprint(hash)::equals).isPresent();
    }

    private Optional<String> platform(String key) {
        return settings.findByScopeAndScopeIdIsNullAndKey(SettingScope.PLATFORM, key).map(Setting::getValue);
    }

    private Setting savePlatform(User admin, String key, String value) {
        Setting row = settings.findByScopeAndScopeIdIsNullAndKey(SettingScope.PLATFORM, key)
                .orElseGet(() -> Setting.builder().scope(SettingScope.PLATFORM).key(key).build());
        row.setValue(value);
        row.setUpdatedBy(admin);
        return settings.save(row);
    }

    static String fingerprint(String hash) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(hash.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
