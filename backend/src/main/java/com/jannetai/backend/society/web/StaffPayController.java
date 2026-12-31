package com.jannetai.backend.society.web;

import com.jannetai.backend.society.staffpay.StaffPayService;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.PayMonthRequest;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.PayRequest;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.StaffMonth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Society Admin: attendance of a month and salaries. */
@RestController
@RequestMapping("/api/v1/society/staff-pay")
@Tag(name = "Society staff pay", description = "Attendance and salaries, only for the Society Admin")
public class StaffPayController {

    private final StaffPayService service;

    public StaffPayController(StaffPayService service) {
        this.service = service;
    }

    @Operation(summary = "Attendance and salaries of a month (2026-12)")
    @GetMapping
    public StaffMonth month(@RequestParam(required = false) String period) {
        return service.month(period);
    }

    @Operation(summary = "The agreed pay of one person for the coming months")
    @PutMapping("/{staffId}")
    public StaffMonth setPay(@PathVariable long staffId, @RequestBody PayRequest request) {
        return service.setPay(staffId, request);
    }

    @Operation(summary = "Mark salaries as paid; the ledger gets one sum without names")
    @PostMapping("/pay")
    public StaffMonth pay(@RequestBody PayMonthRequest request) {
        return service.pay(request);
    }
}
