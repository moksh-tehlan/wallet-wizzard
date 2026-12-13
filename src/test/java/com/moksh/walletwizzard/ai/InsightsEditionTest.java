package com.moksh.walletwizzard.ai;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InsightsEditionTest {

    @Test
    void newSetStartsAtSevenInTheMorning() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        assertEquals(today.minusDays(1), AiService.insightsEdition(today.atTime(6, 59)));
        assertEquals(today, AiService.insightsEdition(today.atTime(7, 0)));
        assertEquals(today, AiService.insightsEdition(today.atTime(23, 59)));
        assertEquals(today, AiService.insightsEdition(LocalDateTime.of(2026, 12, 15, 0, 30)));
    }
}
