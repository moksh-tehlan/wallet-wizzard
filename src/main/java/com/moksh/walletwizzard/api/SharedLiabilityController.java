package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.AccountShareSummaryDto;
import com.moksh.walletwizzard.service.AccountParticipantService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.UUID;

@RestController
@RequestMapping("/api/accounts/{accountId}/participants")
@RequiredArgsConstructor
public class SharedLiabilityController {

    private final AccountParticipantService participantService;

    /** Returns the updated share summary (same shape as GET), like the loan participant endpoints. */
    // Mapped inside the transaction so lazy relations load before it closes (open-in-view is off).
    @Transactional
    @PostMapping
    public ResponseEntity<AccountShareSummaryDto> add(
            @PathVariable UUID accountId,
            @RequestParam UUID personId,
            @RequestParam BigDecimal sharePercent,
            @RequestParam(required = false) String notes) {
        participantService.addParticipant(accountId, personId, sharePercent, notes);
        return ResponseEntity.status(HttpStatus.CREATED).body(participantService.getShareSummary(accountId));
    }

    @GetMapping
    public AccountShareSummaryDto summary(@PathVariable UUID accountId) {
        return participantService.getShareSummary(accountId);
    }

    @DeleteMapping("/{personId}")
    public ResponseEntity<Void> remove(@PathVariable UUID accountId, @PathVariable UUID personId) {
        participantService.removeParticipant(accountId, personId);
        return ResponseEntity.noContent().build();
    }
}
