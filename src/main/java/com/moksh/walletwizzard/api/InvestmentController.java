package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.InvestmentDto;
import com.moksh.walletwizzard.dto.CreateInvestmentRequest;
import com.moksh.walletwizzard.entity.Investment;
import com.moksh.walletwizzard.enums.InvestmentType;
import com.moksh.walletwizzard.service.InvestmentService;
import com.moksh.walletwizzard.service.MfNavService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/investments")
@RequiredArgsConstructor
public class InvestmentController {

    private final InvestmentService investmentService;

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<InvestmentDto> create(@Valid @RequestBody CreateInvestmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(InvestmentDto.from(investmentService.addInvestment(request)));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @GetMapping
    public List<InvestmentDto> portfolio(@RequestParam(required = false) InvestmentType type) {
        return investmentService.getPortfolio(type).stream().map(InvestmentDto::from).toList();
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping("/{id}/contribute")
    public InvestmentDto contribute(@PathVariable UUID id,
                                  @RequestParam BigDecimal amount,
                                  @RequestParam(required = false) BigDecimal units,
                                  @RequestParam(required = false) UUID bankAccountId) {
        return InvestmentDto.from(investmentService.recordContribution(id, amount, units, bankAccountId));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping("/{id}/close")
    public InvestmentDto close(@PathVariable UUID id,
                             @RequestParam UUID bankAccountId,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return InvestmentDto.from(investmentService.closeInvestment(id, bankAccountId, date));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping("/{id}/auto-contribute")
    public InvestmentDto autoContribute(@PathVariable UUID id, @RequestParam UUID bankAccountId) {
        return InvestmentDto.from(investmentService.configureAutoContribute(id, bankAccountId));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping("/refresh")
    public List<InvestmentDto> refresh() {
        return investmentService.refreshAll().stream().map(InvestmentDto::from).toList();
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @GetMapping("/upcoming-maturities")
    public List<InvestmentDto> upcomingMaturities(@RequestParam(defaultValue = "30") int days) {
        return investmentService.getUpcomingMaturities(days).stream().map(InvestmentDto::from).toList();
    }

    @GetMapping("/mutual-funds/search")
    public List<MfNavService.SchemeResult> searchMf(@RequestParam String query) {
        return investmentService.searchMutualFunds(query);
    }
}
