package com.jannetai.backend.society.web;

import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.society.SocietyInvitationService;
import com.jannetai.backend.society.dto.InvitationInfo;
import com.jannetai.backend.society.dto.InvitationResponse;
import com.jannetai.backend.society.dto.InviteStaffRequest;
import com.jannetai.backend.society.dto.MembershipResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;

/**
 * Staff invitations. Making them needs the society token of a Society Admin;
 * opening one is public (calls are limited per network by
 * AuthEndpointRateLimitFilter); accepting one needs a signed-in account.
 */
@RestController
@Tag(name = "Society invitations", description = "JanNet Society: one-time links for guards, workers and maintenance staff")
public class SocietyInvitationController {

    private final SocietyInvitationService invitationService;

    public SocietyInvitationController(SocietyInvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @Operation(summary = "Society Admin makes an invitation link (works once, 48 hours, one mobile number)")
    @PostMapping("/api/v1/society/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse invite(@Valid @RequestBody InviteStaffRequest request) {
        return invitationService.invite(request);
    }

    @Operation(summary = "Society Admin: invitations nobody accepted yet")
    @GetMapping("/api/v1/society/invitations")
    public List<InvitationResponse> open() {
        return invitationService.open();
    }

    @PostMapping("/api/v1/society/invitations/{invitationId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String invitationId) {
        invitationService.cancel(invitationId);
    }

    @Operation(summary = "What an invitation link is for (no sign-in)")
    @GetMapping("/api/v1/public/society-invitations/{code}")
    public InvitationInfo info(@PathVariable String code) {
        return invitationService.info(code);
    }

    @Operation(summary = "The signed-in person accepts the invitation")
    @PostMapping("/api/v1/societies/invitations/{code}/accept")
    public MembershipResponse accept(@AuthenticationPrincipal UserPrincipal principal, @PathVariable String code) {
        return invitationService.accept(principal.getUser(), code);
    }
}
