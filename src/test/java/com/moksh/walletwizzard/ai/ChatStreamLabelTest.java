package com.moksh.walletwizzard.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ChatStreamLabelTest {

    @Test
    void toolNamesBecomeWhatThePersonSees() {
        assertThat(AiChatStream.label("get_card_summary")).isEqualTo("Checking your cards…");
        assertThat(AiChatStream.label("list_loans")).isEqualTo("Looking at your loans…");
        assertThat(AiChatStream.label("search_transactions")).isEqualTo("Going through your transactions…");
        assertThat(AiChatStream.label("get_monthly_trend")).isEqualTo("Looking at your trends…");
        assertThat(AiChatStream.label("something_new")).isEqualTo("Looking at your accounts…");
    }
}
