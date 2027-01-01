package com.jannetai.backend.society.web;

import com.jannetai.backend.society.billing.BillPaymentService;
import com.jannetai.backend.society.billing.BillingFiles;
import com.jannetai.backend.society.billing.BillingService;
import com.jannetai.backend.society.billing.ExpenseApprovals;
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.billing.dto.BillingDtos.AmountRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalDecision;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalsResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LimitRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillingSettings;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.CountResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.DuesResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExpenseResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExtraChargeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.MonthResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.MyBillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PayRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.PaymentResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PendingPaymentResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PeriodRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.ReasonRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.RecordPaymentRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.SendRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** Inside the current society: maintenance bills, payments, expenses and the ledger. */
@RestController
@Tag(name = "Society billing", description = "JanNet Society: bills paid straight to the society, expenses, ledger")
public class BillingController {

    private static final String BASE = "/api/v1/society/billing";

    private final BillingService billingService;
    private final BillPaymentService paymentService;
    private final ExpenseApprovals approvals;
    private final LedgerService ledgerService;
    private final BillingFiles files;

    public BillingController(BillingService billingService, BillPaymentService paymentService,
                             LedgerService ledgerService, ExpenseApprovals approvals, BillingFiles files) {
        this.billingService = billingService;
        this.paymentService = paymentService;
        this.ledgerService = ledgerService;
        this.approvals = approvals;
        this.files = files;
    }

    // ----- residents -----

    @Operation(summary = "The bills of my own units")
    @GetMapping(BASE + "/bills/mine")
    public List<MyBillResponse> mine() {
        return paymentService.mine();
    }

    @Operation(summary = "I have paid: the 12-digit UTR number waits for the Society Admin")
    @PostMapping(BASE + "/bills/{billId}/pay")
    public MyBillResponse pay(@PathVariable String billId, @RequestBody PayRequest request) {
        return paymentService.pay(billId, request.utr(), request.paidOn());
    }

    @Operation(summary = "Link to the receipt PDF of a paid bill (its residents and the Society Admin)")
    @PostMapping(BASE + "/bills/{billId}/receipt")
    public LinkResponse receipt(@PathVariable String billId) {
        return paymentService.receipt(billId);
    }

    @Operation(summary = "Residents: money in, money out and what is left in a month (2026-12)")
    @GetMapping(BASE + "/ledger")
    public LedgerResponse ledger(@RequestParam(required = false) String period) {
        return ledgerService.ledger(period);
    }

    @PostMapping(BASE + "/ledger/pdf")
    public LinkResponse ledgerPdf(@RequestParam(required = false) String period) {
        return ledgerService.ledgerPdf(period);
    }

    // ----- Society Admin -----

    @GetMapping(BASE + "/settings")
    public BillingSettings settings() {
        return billingService.settings();
    }

    @PutMapping(BASE + "/settings")
    public BillingSettings saveSettings(@Valid @RequestBody BillingSettings request) {
        return billingService.saveSettings(request);
    }

    @Operation(summary = "Society Admin: every bill of a month with the totals")
    @GetMapping(BASE + "/bills")
    public MonthResponse month(@RequestParam(required = false) String period) {
        return billingService.month(period);
    }

    @Operation(summary = "Society Admin: draft bills for every unit without one; nobody is told yet")
    @PostMapping(BASE + "/drafts")
    public MonthResponse createDrafts(@Valid @RequestBody PeriodRequest request) {
        return billingService.createDrafts(request.period());
    }

    @PostMapping(BASE + "/drafts/delete")
    public MonthResponse deleteDrafts(@Valid @RequestBody PeriodRequest request) {
        return billingService.deleteDrafts(request.period());
    }

    @Operation(summary = "Society Admin: another amount for one draft, once or every month")
    @PutMapping(BASE + "/bills/{billId}/amount")
    public BillResponse changeAmount(@PathVariable String billId, @Valid @RequestBody AmountRequest request) {
        return billingService.changeAmount(billId, request);
    }

    @Operation(summary = "Society Admin: send the drafts of a month to the residents")
    @PostMapping(BASE + "/drafts/send")
    public MonthResponse send(@Valid @RequestBody SendRequest request) {
        return billingService.send(request.period(), request.dueOn());
    }

    @PostMapping(BASE + "/bills/{billId}/remind")
    public CountResponse remind(@PathVariable String billId) {
        return new CountResponse(billingService.remind(billId, null));
    }

    @Operation(summary = "Society Admin: remind every late unit of a month (each at most once a day)")
    @PostMapping(BASE + "/remind")
    public CountResponse remindLate(@Valid @RequestBody PeriodRequest request) {
        return new CountResponse(billingService.remind(null, request.period()));
    }

    @PostMapping(BASE + "/bills/{billId}/cancel")
    public BillResponse cancel(@PathVariable String billId, @RequestBody ReasonRequest request) {
        return billingService.cancel(billId, request.reason());
    }

    @PostMapping(BASE + "/bills/{billId}/remove-penalty")
    public BillResponse removePenalty(@PathVariable String billId, @RequestBody ReasonRequest request) {
        return billingService.removePenalty(billId, request.reason());
    }

    @Operation(summary = "Society Admin: enter money that arrived (UPI, CASH, CHEQUE, BANK)")
    @PostMapping(BASE + "/bills/{billId}/payments")
    public BillResponse record(@PathVariable String billId, @Valid @RequestBody RecordPaymentRequest request) {
        return paymentService.record(billId, request);
    }

    @Operation(summary = "Society Admin: payments whose UTR number must be checked")
    @GetMapping(BASE + "/payments")
    public List<PendingPaymentResponse> pending() {
        return paymentService.pending();
    }

    @PostMapping(BASE + "/payments/{paymentId}/confirm")
    public BillResponse confirm(@PathVariable String paymentId) {
        return paymentService.confirm(paymentId);
    }

    @Operation(summary = "Society Admin: the money did not arrive; the bill is open again")
    @PostMapping(BASE + "/payments/{paymentId}/refuse")
    public BillResponse refuse(@PathVariable String paymentId, @RequestBody ReasonRequest request) {
        return paymentService.refuse(paymentId, request.reason());
    }

    @Operation(summary = "Society Admin: every payment of a bill, newest first")
    @GetMapping(BASE + "/bills/{billId}/payments")
    public List<PaymentResponse> payments(@PathVariable String billId) {
        return paymentService.payments(billId);
    }

    @Operation(summary = "Society Admin: an extra charge for some or all flats, sent at once")
    @PostMapping(BASE + "/extra-charges")
    public CountResponse extraCharge(@Valid @RequestBody ExtraChargeRequest request) {
        return billingService.extraCharge(request);
    }

    @Operation(summary = "Society Admin: unpaid bills of all months, by flat")
    @GetMapping(BASE + "/dues")
    public DuesResponse dues() {
        return billingService.dues();
    }

    @Operation(summary = "Society Admin: remind one flat, or every late flat without unitId (each at most once a day)")
    @PostMapping(BASE + "/dues/remind")
    public CountResponse remindDues(@RequestParam(required = false) String unitId) {
        return new CountResponse(billingService.remindDues(unitId));
    }

    @PostMapping(BASE + "/income")
    @ResponseStatus(HttpStatus.CREATED)
    public IncomeResponse addIncome(@RequestBody IncomeRequest request) {
        return ledgerService.addIncome(request);
    }

    @PostMapping(BASE + "/income/{incomeId}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeIncome(@PathVariable String incomeId, @RequestBody ReasonRequest request) {
        ledgerService.removeIncome(incomeId, request.reason());
    }

    @Operation(summary = "Society Admin: planned and spent of a financial year (2026 = April 2026 to March 2027)")
    @GetMapping(BASE + "/budget")
    public BudgetResponse budget(@RequestParam(required = false) Integer year) {
        return ledgerService.budget(year);
    }

    @PutMapping(BASE + "/budget")
    public BudgetResponse saveBudget(@RequestBody BudgetRequest request) {
        return ledgerService.saveBudget(request);
    }

    @PostMapping(value = BASE + "/expenses", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse addExpense(@RequestParam String title, @RequestParam Integer amount,
                                      @RequestParam(required = false)
                                      @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate spentOn,
                                      @RequestParam(required = false) String category,
                                      @RequestPart(value = "photo", required = false) MultipartFile photo) {
        return ledgerService.addExpense(title, amount, spentOn, category, photo);
    }

    @Operation(summary = "Admin team: big expenses that need or had a second yes, and the limit")
    @GetMapping(BASE + "/approvals")
    public ApprovalsResponse approvals() {
        return approvals.list();
    }

    @Operation(summary = "Society Admin: expenses above this need a second person (0 = off)")
    @PutMapping(BASE + "/approvals/limit")
    public ApprovalsResponse approvalLimit(@RequestBody LimitRequest request) {
        return approvals.setLimit(request.limit());
    }

    @Operation(summary = "Say yes or no; the person who asked can only take it back")
    @PostMapping(BASE + "/approvals/{requestId}")
    public ApprovalsResponse decide(@PathVariable String requestId, @RequestBody ApprovalDecision decision) {
        return approvals.decide(requestId, decision);
    }

    @PostMapping(BASE + "/approvals/{requestId}/photo")
    public LinkResponse approvalPhoto(@PathVariable String requestId) {
        return approvals.photo(requestId);
    }

    @PostMapping(BASE + "/expenses/{expenseId}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeExpense(@PathVariable String expenseId, @RequestBody ReasonRequest request) {
        ledgerService.removeExpense(expenseId, request.reason());
    }

    @PostMapping(BASE + "/expenses/{expenseId}/photo")
    public LinkResponse expensePhoto(@PathVariable String expenseId) {
        return ledgerService.expensePhoto(expenseId);
    }

    // ----- download without login: holding the link is the permission -----

    @GetMapping(BillingFiles.PUBLIC_PATH + "{token}")
    public ResponseEntity<byte[]> file(@PathVariable String token) {
        BillingFiles.File file = files.find(token).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "This link has expired. Download it again from the app."));
        return ResponseEntity.ok()
                .contentType(file.name().endsWith(".csv") ? new MediaType("text", "csv", StandardCharsets.UTF_8)
                        : MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.name()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Referrer-Policy", "no-referrer")
                .body(file.pdf());
    }
}
