package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.CreateDebtRequest;
import com.moksh.walletwizzard.dto.DebtSummary;
import com.moksh.walletwizzard.enums.DebtDirection;
import com.moksh.walletwizzard.service.DebtService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/debts")
@RequiredArgsConstructor
public class DebtController {

    private final DebtService debtService;

    @PostMapping
    public ResponseEntity<DebtSummary> create(@Valid @RequestBody CreateDebtRequest request) {
        var debt = debtService.createDebt(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(debtService.getDebtSummary(debt.getId()));
    }

    @GetMapping
    public List<DebtSummary> list(
            @RequestParam(required = false) DebtDirection direction,
            @RequestParam(required = false) UUID personId) {
        return debtService.listDebts(direction, personId);
    }

    @GetMapping("/{id}")
    public DebtSummary get(@PathVariable UUID id) {
        return debtService.getDebtSummary(id);
    }

    @PostMapping("/{id}/settle")
    public DebtSummary settle(
            @PathVariable UUID id,
            @RequestParam UUID bankAccountId,
            @RequestParam BigDecimal amount,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return debtService.settleDebt(id, bankAccountId, amount, date);
    }
}
