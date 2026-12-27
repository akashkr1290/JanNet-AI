package com.jannetai.backend.society.web;

import com.jannetai.backend.society.SocietyInvitationService;
import com.jannetai.backend.society.dto.InvitationResponse;
import com.jannetai.backend.society.household.HouseholdActivityService;
import com.jannetai.backend.society.household.HouseholdService;
import com.jannetai.backend.society.household.dto.HouseholdDtos.ActivityResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.HomeResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.InviteHomeRequest;
import com.jannetai.backend.society.household.dto.HouseholdDtos.RentedOutRequest;
import com.jannetai.backend.society.household.dto.HouseholdDtos.Rights;
import com.jannetai.backend.society.household.dto.HouseholdDtos.StayRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Inside the current society: the people of my own flats. Removing one: POST /society/members/{id}/remove. */
@RestController
@RequestMapping("/api/v1/society/household")
@Tag(name = "Society household", description = "JanNet Society: who lives in my flat and what each person may do")
public class HouseholdController {

    private final HouseholdService householdService;
    private final SocietyInvitationService invitationService;
    private final HouseholdActivityService activityService;

    public HouseholdController(HouseholdService householdService, SocietyInvitationService invitationService,
                               HouseholdActivityService activityService) {
        this.householdService = householdService;
        this.invitationService = invitationService;
        this.activityService = activityService;
    }

    @Operation(summary = "My flats with their people, rights and open invitations")
    @GetMapping
    public List<HomeResponse> mine() {
        return householdService.mine();
    }

    @Operation(summary = "Owner or co-owner of a rented flat: visitors, daily help and vehicles, to look at only")
    @GetMapping("/{unitId}/activity")
    public ActivityResponse activity(@PathVariable String unitId, @RequestParam(required = false) Integer days) {
        return activityService.of(unitId, days);
    }

    @Operation(summary = "Owner or co-owner: who lives here and runs the flat, the tenant (true) or the owner (false)")
    @PutMapping("/{unitId}/rented-out")
    public List<HomeResponse> rentedOut(@PathVariable String unitId, @Valid @RequestBody RentedOutRequest request) {
        return householdService.setRentedOut(unitId, request.rentedOut());
    }

    @Operation(summary = "What a tenant (only pay) or a family member may do")
    @PutMapping("/members/{membershipId}/rights")
    public List<HomeResponse> rights(@PathVariable String membershipId, @RequestBody Rights rights) {
        return householdService.setRights(membershipId, rights);
    }

    @Operation(summary = "Owner or co-owner: last day of the rent agreement, or none")
    @PutMapping("/members/{membershipId}/stay")
    public List<HomeResponse> stay(@PathVariable String membershipId, @RequestBody StayRequest request) {
        return householdService.setStay(membershipId, request.stayUntil());
    }

    @Operation(summary = "Invite a co-owner, tenant or family member (one-time link, 48 hours, one mobile number)")
    @PostMapping("/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse invite(@Valid @RequestBody InviteHomeRequest request) {
        return invitationService.inviteHome(request);
    }

    @PostMapping("/invitations/{invitationId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String invitationId) {
        invitationService.cancelHome(invitationId);
    }
}
