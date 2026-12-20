package com.moksh.walletwizzard.ai;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InsightsEditionTest {

    @Test
    void newSetStartsAtSevenOnMondayMorning() {
        LocalDate monday = LocalDate.of(2026, 12, 14);
        assertEquals(monday.minusWeeks(1), AiService.insightsEdition(monday.atTime(6, 59)));
        assertEquals(monday, AiService.insightsEdition(monday.atTime(7, 0)));
        assertEquals(monday, AiService.insightsEdition(LocalDateTime.of(2026, 12, 17, 12, 0)));
        assertEquals(monday, AiService.insightsEdition(LocalDateTime.of(2026, 12, 21, 6, 0)));
        assertEquals(monday.plusWeeks(1), AiService.insightsEdition(LocalDateTime.of(2026, 12, 21, 7, 0)));
    }
}
