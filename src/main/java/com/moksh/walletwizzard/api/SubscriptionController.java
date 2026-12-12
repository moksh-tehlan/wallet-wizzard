package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.CreateSubscriptionRequest;
import com.moksh.walletwizzard.dto.SubscriptionDto;
import com.moksh.walletwizzard.entity.Subscription;
import com.moksh.walletwizzard.enums.SubscriptionStatus;
import com.moksh.walletwizzard.service.SubscriptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<SubscriptionDto> create(@Valid @RequestBody CreateSubscriptionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(SubscriptionDto.from(subscriptionService.createSubscription(request)));
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @GetMapping
    public List<SubscriptionDto> list(@RequestParam(required = false) SubscriptionStatus status) {
        return subscriptionService.listSubscriptions(status).stream().map(SubscriptionDto::from).toList();
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @GetMapping("/upcoming")
    public List<SubscriptionDto> upcoming(@RequestParam(defaultValue = "30") int days) {
        return subscriptionService.getUpcomingBills(days).stream().map(SubscriptionDto::from).toList();
    }

    @PostMapping("/{id}/pay")
    public ResponseEntity<Void> recordPayment(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) java.math.BigDecimal amount) {
        subscriptionService.recordPayment(id, date != null ? date : LocalDate.now(), amount);
        return ResponseEntity.ok().build();
    }

    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PatchMapping("/{id}/status")
    public SubscriptionDto updateStatus(@PathVariable UUID id, @RequestParam SubscriptionStatus status) {
        return SubscriptionDto.from(subscriptionService.updateStatus(id, status));
    }
}
