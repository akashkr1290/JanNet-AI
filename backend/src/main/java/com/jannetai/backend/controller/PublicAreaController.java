package com.jannetai.backend.controller;

import com.jannetai.backend.dto.geo.AreaMatchResponse;
import com.jannetai.backend.dto.geo.PincodeAreaResponse;
import com.jannetai.backend.dto.geo.WardRef;
import com.jannetai.backend.service.geo.AdminAreaService;
import com.jannetai.backend.service.geo.AreaResolver;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * "Where do you live?" on the registration screen, before an account exists:
 * the area of the phone's location or of a PIN code, with the wards to pick
 * from. Everything comes from our own government lists (LGD areas, India Post
 * PINs, published ward maps); unlike {@link GeoController} nothing here calls
 * a map provider, so it can be open to everyone. Calls are limited per network
 * by AuthEndpointRateLimitFilter. The point is not stored or logged.
 */
@RestController
@RequestMapping("/api/v1/public/areas")
@RequiredArgsConstructor
@Tag(name = "Areas (public)", description = "Area of a point or PIN code for the registration screen, without an account")
public class PublicAreaController {

    private final AdminAreaService areas;
    private final AreaResolver areaResolver;

    @Operation(summary = "District, towns, Gram Panchayats and villages of a PIN code")
    @GetMapping("/pincodes/{pincode}")
    public PincodeAreaResponse pincode(@PathVariable String pincode) {
        return areas.pincodeFromOwnData(pincode);
    }

    @Operation(summary = "State, district, city or Gram Panchayat, village and ward of a point")
    @GetMapping("/locate")
    public AreaMatchResponse locate(@RequestParam double lat, @RequestParam double lng) {
        GeoController.requireIndia(lat, lng);
        return areaResolver.resolve(lat, lng, null);
    }

    @Operation(summary = "Wards of a city, town or Gram Panchayat (empty when none are on record)")
    @GetMapping("/local-bodies/{code}/wards")
    public List<WardRef> wards(@PathVariable int code) {
        return areas.wards(code);
    }
}
