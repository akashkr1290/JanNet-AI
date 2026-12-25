package com.jannetai.backend.society.web;

import com.jannetai.backend.security.UserPrincipal;
import com.jannetai.backend.society.SocietyDirectoryService;
import com.jannetai.backend.society.SocietyProofService;
import com.jannetai.backend.society.dto.JoinSocietyRequest;
import com.jannetai.backend.society.dto.MembershipResponse;
import com.jannetai.backend.society.dto.SocietySearchResult;
import com.jannetai.backend.society.dto.UnitOption;
import com.jannetai.backend.society.entity.ProofType;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** JanNet Society: find a society, pick a flat, and send or withdraw a join request. */
@RestController
@RequestMapping("/api/v1/societies")
@Tag(name = "Societies", description = "JanNet Society: memberships and entering a society")
public class SocietyDirectoryController {

    private final SocietyDirectoryService directoryService;
    private final SocietyProofService proofService;

    public SocietyDirectoryController(SocietyDirectoryService directoryService, SocietyProofService proofService) {
        this.directoryService = directoryService;
        this.proofService = proofService;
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

    /** Adds a photo of the rent agreement or electricity bill to my waiting request, or replaces it. */
    @PostMapping(value = "/memberships/{membershipId}/proof", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MembershipResponse addProof(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable String membershipId,
                                       @RequestParam("proofType") ProofType proofType,
                                       @RequestPart("photo") MultipartFile photo) {
        return proofService.add(principal.getUser(), membershipId, proofType, photo);
    }

    @PostMapping("/memberships/{membershipId}/cancel")
    public MembershipResponse cancel(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable String membershipId) {
        return directoryService.cancel(principal.getUser(), membershipId);
    }
}
