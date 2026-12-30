package com.jannetai.backend.society.web;

import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.society.SocietyAdminService;
import com.jannetai.backend.society.dto.AddSocietyAdminRequest;
import com.jannetai.backend.society.dto.CreateSocietyRequest;
import com.jannetai.backend.society.dto.SocietyAdminResponse;
import com.jannetai.backend.society.dto.SocietyResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * JanNet Society onboarding by the platform's Super Admin: create a society
 * (with its own database), retry a failed creation, and name its Society
 * Admin. Super Admin only; platform Admins cannot create societies.
 */
@RestController
@RequestMapping("/api/v1/admin/societies")
@Tag(name = "Admin Societies", description = "JanNet Society onboarding (Super Admin)")
public class AdminSocietyController {

    private final SocietyAdminService adminService;

    public AdminSocietyController(SocietyAdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<SocietyResponse> list() {
        return adminService.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SocietyResponse create(@AuthenticationPrincipal UserPrincipal principal,
                                  @Valid @RequestBody CreateSocietyRequest request) {
        return adminService.create(principal.getUser(), request);
    }

    @PostMapping("/{societyId}/provision")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SocietyResponse provisionAgain(@AuthenticationPrincipal UserPrincipal principal,
                                          @PathVariable String societyId) {
        return adminService.provisionAgain(principal.getUser(), societyId);
    }

    @PostMapping("/{societyId}/admins")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public SocietyAdminResponse addAdmin(@AuthenticationPrincipal UserPrincipal principal,
                                         @PathVariable String societyId,
                                         @Valid @RequestBody AddSocietyAdminRequest request) {
        return adminService.addAdmin(principal.getUser(), societyId, request);
    }

    @GetMapping("/{societyId}/admins")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<SocietyAdminResponse> admins(@PathVariable String societyId) {
        return adminService.admins(societyId);
    }

    @DeleteMapping("/{societyId}/admins/{membershipId}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public List<SocietyAdminResponse> removeAdmin(@AuthenticationPrincipal UserPrincipal principal,
                                                  @PathVariable String societyId, @PathVariable String membershipId) {
        return adminService.removeAdmin(principal.getUser(), societyId, membershipId);
    }
}
