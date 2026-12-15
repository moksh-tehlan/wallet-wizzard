package com.moksh.walletwizzard.ai;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RupeesFormatTest {
    @Test
    void indianGrouping() {
        assertEquals("₹999", AiService.rupees(new BigDecimal("999")));
        assertEquals("₹1,000", AiService.rupees(new BigDecimal("1000")));
        assertEquals("₹76,100", AiService.rupees(new BigDecimal("76100")));
        assertEquals("₹1,24,745", AiService.rupees(new BigDecimal("124744.57")));
        assertEquals("₹12,86,456", AiService.rupees(new BigDecimal("1286456")));
        assertEquals("₹1,00,00,000", AiService.rupees(new BigDecimal("10000000")));
    }
}
