package com.jannetai.backend.society.web;

import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.society.SocietyAccessService;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.dto.CurrentSocietyResponse;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.SocietyEntryResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * JanNet Society entry points for any logged-in person: list my societies,
 * enter one (get a society token), and see which society a request runs in.
 */
@RestController
@RequestMapping("/api/v1/societies")
@Tag(name = "Societies", description = "JanNet Society: memberships and entering a society")
public class SocietyController {

    private final SocietyAccessService accessService;

    public SocietyController(SocietyAccessService accessService) {
        this.accessService = accessService;
    }

    @GetMapping("/mine")
    public List<MembershipResponse> mine(@AuthenticationPrincipal UserPrincipal principal) {
        return accessService.myMemberships(principal.getUser());
    }

    @PostMapping("/{societyId}/enter")
    public SocietyEntryResponse enter(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable String societyId) {
        return accessService.enter(principal.getUser(), societyId);
    }

    /** Requires a society token (HTTP 403 otherwise). */
    @GetMapping("/current")
    public CurrentSocietyResponse current() {
        SocietyContext.CurrentSociety society = SocietyContext.require();
        return new CurrentSocietyResponse(society.publicId(), society.name(), society.roles());
    }
}
