package com.moksh.walletwizzard.api;

import com.moksh.walletwizzard.dto.CardSummaryDto;
import com.moksh.walletwizzard.service.CardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class CardController {

    private final CardService cardService;

    @GetMapping("/api/cards")
    public List<CardSummaryDto> list() {
        return cardService.listCards();
    }

    @GetMapping("/api/cards/{id}")
    public CardSummaryDto get(@PathVariable UUID id) {
        return cardService.getCard(id);
    }

    /** Sets limit and billing cycle; omitted values are cleared. */
    @PatchMapping("/api/accounts/{id}/card-details")
    public CardSummaryDto updateDetails(@PathVariable UUID id,
                                        @RequestParam(required = false) BigDecimal creditLimit,
                                        @RequestParam(required = false) Integer statementDay,
                                        @RequestParam(required = false) Integer dueDay) {
        return cardService.updateCardDetails(id, creditLimit, statementDay, dueDay);
    }

    /** This card uses [cardId]'s credit limit (an add-on card); omit cardId to give it its own limit again. */
    @PatchMapping("/api/accounts/{id}/shares-limit-with")
    public CardSummaryDto shareLimit(@PathVariable UUID id, @RequestParam(required = false) UUID cardId) {
        return cardService.shareLimit(id, cardId);
    }
}
