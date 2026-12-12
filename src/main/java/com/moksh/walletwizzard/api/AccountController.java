package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.AccountDto;
import com.moksh.walletwizzard.dto.CreateAccountRequest;
import com.moksh.walletwizzard.entity.Account;
import com.moksh.walletwizzard.enums.AccountSubType;
import com.moksh.walletwizzard.enums.AccountType;
import com.moksh.walletwizzard.reporting.ReportingService;
import com.moksh.walletwizzard.reporting.dto.AccountBalanceDto;
import com.moksh.walletwizzard.service.AccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService accountService;
    private final ReportingService reportingService;

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<AccountDto> create(@Valid @RequestBody CreateAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountDto.from(accountService.createAccount(request)));
    }

    @GetMapping
    public List<AccountBalanceDto> list(
            @RequestParam(required = false) AccountType type,
            @RequestParam(required = false) AccountSubType subType) {
        return reportingService.getAccountBalances(type, subType);
    }

    @GetMapping("/{id}")
    public Account get(@PathVariable UUID id) {
        return accountService.getById(id);
    }

    @GetMapping("/{id}/balance")
    public BigDecimal balance(@PathVariable UUID id,
                              @RequestParam(required = false) LocalDate asOfDate) {
        return asOfDate != null
                ? accountService.getBalanceAsOf(id, asOfDate)
                : accountService.getBalance(id);
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PatchMapping("/{id}/name")
    public AccountDto rename(@PathVariable UUID id, @RequestParam String name) {
        return AccountDto.from(accountService.rename(id, name));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PatchMapping("/{id}/notes")
    public AccountDto updateNotes(@PathVariable UUID id, @RequestParam(required = false) String notes) {
        return AccountDto.from(accountService.updateNotes(id, notes));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        accountService.deactivate(id);
        return ResponseEntity.noContent().build();
    }
}
