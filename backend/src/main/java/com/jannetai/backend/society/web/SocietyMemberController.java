package com.jannetai.backend.society.web;

import com.jannetai.backend.society.SocietyMemberService;
import com.jannetai.backend.society.SocietyProofService;
import com.jannetai.backend.society.dto.AddStaffRequest;
import com.jannetai.backend.society.dto.MemberResponse;
import com.jannetai.backend.society.dto.ProofResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: join requests and members (Society Admin; owners for their own flats). */
@RestController
@RequestMapping("/api/v1/society/members")
@Tag(name = "Society members", description = "JanNet Society: join requests and members")
public class SocietyMemberController {

    private final SocietyMemberService memberService;
    private final SocietyProofService proofService;

    public SocietyMemberController(SocietyMemberService memberService, SocietyProofService proofService) {
        this.memberService = memberService;
        this.proofService = proofService;
    }

    @GetMapping
    public List<MemberResponse> list(@RequestParam(value = "status", required = false) MembershipStatus status) {
        return memberService.list(status);
    }

    /** Society Admin looks at the proof of a waiting request (a link that works for 5 minutes). */
    @GetMapping("/{membershipId}/proof")
    public ProofResponse proof(@PathVariable String membershipId) {
        return proofService.view(membershipId);
    }

    @PostMapping("/{membershipId}/ask-proof")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void askForProof(@PathVariable String membershipId) {
        proofService.ask(membershipId);
    }

    @PostMapping("/{membershipId}/approve")
    public MemberResponse approve(@PathVariable String membershipId) {
        return memberService.approve(membershipId);
    }

    @PostMapping("/{membershipId}/reject")
    public MemberResponse reject(@PathVariable String membershipId) {
        return memberService.reject(membershipId);
    }

    /** Society Admin gives an existing JanNet account a staff role (by mobile number). */
    @PostMapping("/staff")
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse addStaff(@Valid @RequestBody AddStaffRequest request) {
        return memberService.addStaff(request);
    }

    @Operation(summary = "Co-owner, tenant or family member leaves the flat themselves")
    @PostMapping("/{membershipId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable String membershipId) {
        memberService.leave(membershipId);
    }

    @Operation(summary = "A Society Admin another admin wants to remove stays")
    @PostMapping("/{membershipId}/keep")
    public MemberResponse keep(@PathVariable String membershipId) {
        return memberService.keepAdmin(membershipId);
    }

    @Operation(summary = "Remove a member; another Society Admin only goes when a second admin calls this too")
    @PostMapping("/{membershipId}/remove")
    public MemberResponse remove(@PathVariable String membershipId) {
        return memberService.remove(membershipId);
    }
}
