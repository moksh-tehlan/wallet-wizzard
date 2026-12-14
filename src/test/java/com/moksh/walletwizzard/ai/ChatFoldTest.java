package com.moksh.walletwizzard.ai;

import com.moksh.walletwizzard.ai.AiDtos.ChatTurn;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatFoldTest {

    private static List<ChatTurn> turns(int n, int chars) {
        List<ChatTurn> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new ChatTurn(i % 2 == 0 ? "user" : "assistant", "x".repeat(chars)));
        return out;
    }

    @Test
    void shortConversationsAreSentAsIs() {
        assertEquals(0, AiService.foldCount(null, turns(10, 200)));
    }

    @Test
    void fewTurnsAreNeverFoldedEvenIfLong() {
        assertEquals(0, AiService.foldCount(null, turns(AiService.KEEP_RECENT, 4000)));
    }

    @Test
    void longConversationsKeepOnlyTheRecentTurns() {
        assertEquals(14, AiService.foldCount(null, turns(20, 2000)));
    }

    @Test
    void aLongSummaryCountsTowardsTheLimit() {
        assertEquals(4, AiService.foldCount("s".repeat(24000), turns(10, 10)));
    }
}
