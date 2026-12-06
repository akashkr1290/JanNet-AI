package com.jannetai.backend.society.web;

import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.society.SocietyDirectoryService;
import com.jannetai.backend.society.dto.JoinSocietyRequest;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.SocietySearchResult;
import com.jannetai.backend.society.dto.UnitOption;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** JanNet Society: find a society, pick a flat, and send or withdraw a join request. */
@RestController
@RequestMapping("/api/v1/societies")
@Tag(name = "Societies", description = "JanNet Society: memberships and entering a society")
public class SocietyDirectoryController {

    private final SocietyDirectoryService directoryService;

    public SocietyDirectoryController(SocietyDirectoryService directoryService) {
        this.directoryService = directoryService;
    }

    @GetMapping("/search")
    public List<SocietySearchResult> search(@RequestParam("q") String query) {
        return directoryService.search(query);
    }

    @GetMapping("/{societyId}/units")
    public List<UnitOption> units(@PathVariable String societyId,
                                  @RequestParam(value = "q", required = false) String query) {
        return directoryService.units(societyId, query);
    }

    @PostMapping("/{societyId}/join")
    @ResponseStatus(HttpStatus.CREATED)
    public MembershipResponse join(@AuthenticationPrincipal UserPrincipal principal,
                                   @PathVariable String societyId,
                                   @Valid @RequestBody JoinSocietyRequest request) {
        return directoryService.join(principal.getUser(), societyId, request);
    }

    @PostMapping("/memberships/{membershipId}/cancel")
    public MembershipResponse cancel(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable String membershipId) {
        return directoryService.cancel(principal.getUser(), membershipId);
    }
}
