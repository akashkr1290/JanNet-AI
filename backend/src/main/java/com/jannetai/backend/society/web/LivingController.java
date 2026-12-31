package com.jannetai.backend.society.web;

import com.jannetai.backend.society.gate.ExpectedDeliveryService;
import com.jannetai.backend.society.living.AmenityMoneyService;
import com.jannetai.backend.society.living.AmenityService;
import com.jannetai.backend.society.living.ContactService;
import com.jannetai.backend.society.living.MoveService;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityDayResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingDecision;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingMoneyResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingPaidRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingSettleRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ClosureRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ContactRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ContactResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.ExpectRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ExpectedResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveDecision;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/** Inside the current society: contacts, expected deliveries, moving in or out, amenities. */
@RestController
@RequestMapping("/api/v1/society")
@Tag(name = "Society living", description = "Contacts, expected deliveries, moving in or out and amenities")
public class LivingController {

    private final ContactService contactService;
    private final ExpectedDeliveryService expectedDeliveryService;
    private final MoveService moveService;
    private final AmenityService amenityService;
    private final AmenityMoneyService amenityMoneyService;

    public LivingController(ContactService contactService, ExpectedDeliveryService expectedDeliveryService,
                            MoveService moveService, AmenityService amenityService, AmenityMoneyService amenityMoneyService) {
        this.contactService = contactService;
        this.expectedDeliveryService = expectedDeliveryService;
        this.moveService = moveService;
        this.amenityService = amenityService;
        this.amenityMoneyService = amenityMoneyService;
    }

    @Operation(summary = "Numbers everybody in the society may call")
    @GetMapping("/contacts")
    public List<ContactResponse> contacts() {
        return contactService.list();
    }

    @Operation(summary = "Society Admin adds a contact")
    @PostMapping("/contacts")
    @ResponseStatus(HttpStatus.CREATED)
    public List<ContactResponse> addContact(@RequestBody ContactRequest request) {
        return contactService.add(request);
    }

    @DeleteMapping("/contacts/{contactId}")
    public List<ContactResponse> removeContact(@PathVariable String contactId) {
        return contactService.remove(contactId);
    }

    @Operation(summary = "Resident: deliveries my flat still expects")
    @GetMapping("/gate/expected")
    public List<ExpectedResponse> expected() {
        return expectedDeliveryService.mine();
    }

    @Operation(summary = "Resident answers a delivery before it comes (used once)")
    @PostMapping("/gate/expected")
    @ResponseStatus(HttpStatus.CREATED)
    public List<ExpectedResponse> expect(@RequestBody ExpectRequest request) {
        return expectedDeliveryService.add(request);
    }

    @PostMapping("/gate/expected/{deliveryId}/cancel")
    public List<ExpectedResponse> cancelExpected(@PathVariable String deliveryId) {
        return expectedDeliveryService.cancel(deliveryId);
    }

    @Operation(summary = "Moving in or out: the Society Admin sees all requests, others their own")
    @GetMapping("/moves")
    public List<MoveResponse> moves() {
        return moveService.list();
    }

    @Operation(summary = "Guard desk: approved for today")
    @GetMapping("/moves/today")
    public List<MoveResponse> movesToday() {
        return moveService.today();
    }

    @Operation(summary = "Owner, co-owner or tenant asks to move in or out on a day")
    @PostMapping("/moves")
    @ResponseStatus(HttpStatus.CREATED)
    public MoveResponse askMove(@RequestBody MoveRequest request) {
        return moveService.ask(request);
    }

    @PostMapping("/moves/{moveId}/cancel")
    public MoveResponse cancelMove(@PathVariable String moveId) {
        return moveService.cancel(moveId);
    }

    @Operation(summary = "Society Admin approves or refuses (a refusal needs a reason)")
    @PostMapping("/moves/{moveId}/decide")
    public MoveResponse decideMove(@PathVariable String moveId, @RequestBody MoveDecision request) {
        return moveService.decide(moveId, request.approve(), request.note());
    }

    @Operation(summary = "What can be booked")
    @GetMapping("/amenities")
    public List<AmenityResponse> amenities() {
        return amenityService.list();
    }

    @Operation(summary = "Society Admin adds something that can be booked")
    @PostMapping("/amenities")
    @ResponseStatus(HttpStatus.CREATED)
    public List<AmenityResponse> addAmenity(@RequestBody AmenityRequest request) {
        return amenityService.add(request);
    }

    @Operation(summary = "Society Admin changes hours, price and rules; coming bookings stay as they are")
    @PutMapping("/amenities/{amenityId}")
    public List<AmenityResponse> changeAmenity(@PathVariable String amenityId, @RequestBody AmenityRequest request) {
        return amenityService.change(amenityId, request);
    }

    @Operation(summary = "Society Admin sets the photo; without a file the photo goes away")
    @PostMapping(value = "/amenities/{amenityId}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<AmenityResponse> amenityPhoto(@PathVariable String amenityId,
                                              @RequestParam(value = "photo", required = false) MultipartFile photo) {
        return amenityService.photo(amenityId, photo);
    }

    @Operation(summary = "Society Admin closes it for some days; bookings on them are cancelled and the people told")
    @PostMapping("/amenities/{amenityId}/closures")
    @ResponseStatus(HttpStatus.CREATED)
    public List<AmenityResponse> closeAmenity(@PathVariable String amenityId, @RequestBody ClosureRequest request) {
        return amenityService.close(amenityId, request);
    }

    @DeleteMapping("/amenities/{amenityId}/closures/{closureId}")
    public List<AmenityResponse> openAmenity(@PathVariable String amenityId, @PathVariable String closureId) {
        return amenityService.openAgain(amenityId, closureId);
    }

    @Operation(summary = "Society Admin removes it; coming bookings are cancelled and the people told")
    @DeleteMapping("/amenities/{amenityId}")
    public List<AmenityResponse> removeAmenity(@PathVariable String amenityId) {
        return amenityService.remove(amenityId);
    }

    @Operation(summary = "Free and taken times of one day (Indian date, default today)")
    @GetMapping("/amenities/{amenityId}/day")
    public AmenityDayResponse amenityDay(@PathVariable String amenityId, @RequestParam(required = false)
                                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day) {
        return amenityService.day(amenityId, day);
    }

    @PostMapping("/amenities/{amenityId}/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse book(@PathVariable String amenityId, @RequestBody BookRequest request) {
        return amenityService.book(amenityId, request);
    }

    @Operation(summary = "Coming bookings: all for the Society Admin, others those of their flats")
    @GetMapping("/amenities/bookings")
    public List<BookingResponse> bookings() {
        return amenityService.bookings();
    }

    @Operation(summary = "Society Admin approves or refuses a waiting booking (a refusal needs a reason)")
    @PostMapping("/amenities/bookings/{bookingId}/decide")
    public BookingResponse decideBooking(@PathVariable String bookingId, @RequestBody BookingDecision request) {
        return amenityService.decide(bookingId, request);
    }

    @Operation(summary = "Society Admin: bookings that are not paid, paid, or have money to give back")
    @GetMapping("/amenities/bookings/money")
    public List<BookingMoneyResponse> bookingMoney() {
        return amenityMoneyService.list();
    }

    @Operation(summary = "Society Admin: price and deposit arrived; the price goes into the ledger")
    @PostMapping("/amenities/bookings/{bookingId}/paid")
    public List<BookingMoneyResponse> bookingPaid(@PathVariable String bookingId, @RequestBody BookingPaidRequest request) {
        return amenityMoneyService.paid(bookingId, request);
    }

    @PostMapping("/amenities/bookings/{bookingId}/not-paid")
    public List<BookingMoneyResponse> bookingNotPaid(@PathVariable String bookingId) {
        return amenityMoneyService.notPaid(bookingId);
    }

    @Operation(summary = "Society Admin: deposit (or the money of a cancelled booking) given back, less what is kept")
    @PostMapping("/amenities/bookings/{bookingId}/settle")
    public List<BookingMoneyResponse> settleBooking(@PathVariable String bookingId,
                                                    @RequestBody BookingSettleRequest request) {
        return amenityMoneyService.settle(bookingId, request);
    }

    @PostMapping("/amenities/bookings/{bookingId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelBooking(@PathVariable String bookingId) {
        amenityService.cancel(bookingId);
    }
}
