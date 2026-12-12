package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.reporting.ReportingService;
import com.moksh.walletwizzard.reporting.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportingController {

    private final ReportingService reportingService;

    @GetMapping("/cash-flow")
    public CashFlowDto cashFlow(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportingService.getCashFlow(from, to);
    }

    @GetMapping("/net-worth")
    public NetWorthDto netWorth(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return reportingService.getNetWorth(asOf);
    }

    @GetMapping("/liquid-net-worth")
    public LiquidNetWorthDto liquidNetWorth() {
        return reportingService.getLiquidNetWorth();
    }

    @GetMapping("/spending/by-category")
    public List<SpendingByCategoryDto> byCategory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportingService.getSpendingByCategory(from, to);
    }

    @GetMapping("/spending/by-merchant")
    public List<SpendingByMerchantDto> byMerchant(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportingService.getSpendingByMerchant(from, to);
    }

    @GetMapping("/monthly/{year}/{month}")
    public MonthlyReportDto monthly(@PathVariable int year, @PathVariable int month) {
        return reportingService.getMonthlyReport(year, month);
    }

    @GetMapping("/monthly-trend")
    public MonthlyTrendDto monthlyTrend(@RequestParam(defaultValue = "6") int months) {
        return reportingService.getMonthlyTrend(months);
    }

    @GetMapping("/spending-averages")
    public List<SpendingAverageDto> spendingAverages(@RequestParam(defaultValue = "3") int months) {
        return reportingService.getSpendingAverages(months);
    }

    @GetMapping("/cash-flow-projection")
    public CashFlowProjectionDto projection(@RequestParam(defaultValue = "6") int months) {
        return reportingService.getCashFlowProjection(months);
    }

    @GetMapping("/health-score")
    public FinancialHealthDto healthScore() {
        return reportingService.getFinancialHealthScore();
    }

    @GetMapping("/merchant-category-suggestion")
    public MerchantCategorySuggestionDto merchantSuggestion(@RequestParam String merchant) {
        return reportingService.suggestCategoryForMerchant(merchant);
    }
}
