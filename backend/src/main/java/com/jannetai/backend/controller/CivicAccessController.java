package com.jannetai.backend.controller;

import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessAdminResponse;
import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessResponse;
import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicAccessUpdateRequest;
import com.jannetai.backend.dto.civic.CivicAccessDtos.CivicPasscodeRequest;
import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.service.civic.CivicAccessService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** "Coming soon" for the Civic side: opened for everyone by an administrator, or for one account with the passcode. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Civic access", description = "Coming soon and passcode for the Civic side")
public class CivicAccessController {

    private final CivicAccessService civicAccess;

    @GetMapping("/api/v1/users/me/civic-access")
    public CivicAccessResponse mine(@AuthenticationPrincipal UserPrincipal principal) {
        return civicAccess.mine(principal.getUser());
    }

    @PostMapping("/api/v1/users/me/civic-access")
    public CivicAccessResponse unlock(@AuthenticationPrincipal UserPrincipal principal,
                                      @Valid @RequestBody CivicPasscodeRequest request) {
        return civicAccess.unlock(principal.getUser(), request.passcode());
    }

    @DeleteMapping("/api/v1/users/me/civic-access")
    public CivicAccessResponse lock(@AuthenticationPrincipal UserPrincipal principal) {
        return civicAccess.lock(principal.getUser());
    }

    @GetMapping("/api/v1/admin/civic-access")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public CivicAccessAdminResponse adminView() {
        return civicAccess.adminView();
    }

    @PutMapping("/api/v1/admin/civic-access")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
    public CivicAccessAdminResponse update(@AuthenticationPrincipal UserPrincipal principal,
                                           @Valid @RequestBody CivicAccessUpdateRequest request) {
        return civicAccess.update(principal.getUser(), request);
    }
}
