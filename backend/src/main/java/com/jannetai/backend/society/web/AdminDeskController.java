package com.jannetai.backend.society.web;

import com.jannetai.backend.society.admin.AdminDeskService;
import com.jannetai.backend.society.admin.dto.AdminDtos.FlatPage;
import com.jannetai.backend.society.admin.dto.AdminDtos.FlatRow;
import com.jannetai.backend.society.admin.dto.AdminDtos.TodayResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The Society Admin's home and the list of people and flats. */
@RestController
@RequestMapping("/api/v1/society/admin")
@Tag(name = "Society admin desk", description = "What waits for the Society Admin, people and flats")
public class AdminDeskController {

    private final AdminDeskService service;

    public AdminDeskController(AdminDeskService service) {
        this.service = service;
    }

    @Operation(summary = "Society Admin: what waits, the newest bills, who is inside")
    @GetMapping("/today")
    public TodayResponse today() {
        return service.today();
    }

    @Operation(summary = "Society Admin: every flat with people, vehicles and unpaid bills")
    @GetMapping("/flats")
    public List<FlatRow> flats() {
        return service.flats();
    }

    @Operation(summary = "Society Admin: one flat with mobile numbers and open repairs")
    @GetMapping("/flats/{unitId}")
    public FlatPage flat(@PathVariable String unitId) {
        return service.flat(unitId);
    }
}
