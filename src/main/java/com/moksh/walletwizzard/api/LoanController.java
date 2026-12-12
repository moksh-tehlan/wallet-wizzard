package com.moksh.walletwizzard.api;

import org.springframework.format.annotation.DateTimeFormat;
import com.moksh.walletwizzard.dto.*;
import com.moksh.walletwizzard.service.LoanScheduleService;
import com.moksh.walletwizzard.service.LoanService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/loans")
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;
    private final LoanScheduleService loanScheduleService;

    @PostMapping
    public ResponseEntity<LoanSummary> create(@Valid @RequestBody CreateLoanRequest request) {
        var loan = loanService.createLoan(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(loanService.getLoanSummary(loan.getId()));
    }

    @GetMapping
    public List<LoanSummary> list() {
        return loanService.listLoans();
    }

    @GetMapping("/{id}")
    public LoanSummary get(@PathVariable UUID id) {
        return loanService.getLoanSummary(id);
    }

    @PostMapping("/{id}/payment")
    public LoanSummary recordPayment(@PathVariable UUID id,
                                     @Valid @RequestBody RecordLoanPaymentRequest request) {
        loanService.recordPayment(request);
        return loanService.getLoanSummary(id);
    }

    // ── Schedule ──────────────────────────────────────────────────────────────

    @PostMapping("/{id}/schedule/generate")
    public List<InstallmentDto> generateSchedule(@PathVariable UUID id,
                                                  @RequestParam int installments,
                                                  @RequestParam LocalDate firstDueDate) {
        return loanScheduleService.generateSchedule(id, installments, firstDueDate);
    }

    @GetMapping("/{id}/schedule")
    public List<InstallmentDto> getSchedule(@PathVariable UUID id) {
        return loanScheduleService.getSchedule(id);
    }

    @PostMapping("/{id}/schedule/{installmentId}/pay")
    public InstallmentDto payInstallment(@PathVariable UUID id,
                                         @PathVariable UUID installmentId,
                                         @RequestParam UUID bankAccountId,
                                         @RequestParam(required = false) LocalDate date) {
        return loanScheduleService.payInstallment(installmentId, bankAccountId, date);
    }

    @PostMapping("/{id}/auto-pay")
    public LoanSummary setAutoPay(@PathVariable UUID id, @RequestParam UUID bankAccountId) {
        loanService.setDefaultBankAccount(id, bankAccountId);
        return loanService.getLoanSummary(id);
    }

    // ── Participants ──────────────────────────────────────────────────────────

    @PostMapping("/{id}/participants")
    public LoanShareSummaryDto addParticipant(@PathVariable UUID id,
                                               @RequestParam UUID personId,
                                               @RequestParam BigDecimal sharePercent,
                                               @RequestParam(required = false) String notes) {
        loanScheduleService.addParticipant(id, personId, sharePercent, notes);
        return loanScheduleService.getShareSummary(id);
    }

    @GetMapping("/{id}/participants")
    public LoanShareSummaryDto getParticipants(@PathVariable UUID id) {
        return loanScheduleService.getShareSummary(id);
    }

    @PostMapping("/{id}/participants/settle")
    public LoanShareSummaryDto settleParticipant(@PathVariable UUID id,
                                                  @RequestParam UUID personId,
                                                  @RequestParam BigDecimal amount,
                                                  @RequestParam UUID bankAccountId,
                                                  @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        loanScheduleService.settleParticipantShare(id, personId, amount, bankAccountId, date);
        return loanScheduleService.getShareSummary(id);
    }

    @GetMapping("/upcoming-payments")
    public List<UpcomingPaymentDto> upcomingPayments(@RequestParam(defaultValue = "30") int days) {
        return loanScheduleService.getUpcomingPayments(days);
    }
}
