package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.reporting.dto.BudgetStatusDto;
import com.moksh.walletwizzard.service.BudgetService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/budgets")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;

    @PutMapping("/{accountId}")
    public ResponseEntity<Void> set(@PathVariable UUID accountId, @RequestParam BigDecimal amount) {
        budgetService.setBudget(accountId, amount);
        return ResponseEntity.ok().build();
    }

    @GetMapping
    public List<BudgetStatusDto> status(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        YearMonth ym = YearMonth.now();
        return budgetService.getBudgetStatus(
                year != null ? year : ym.getYear(),
                month != null ? month : ym.getMonthValue());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        budgetService.deleteBudget(id);
        return ResponseEntity.noContent().build();
    }
}
