package com.moksh.walletwizzard.account;

import com.moksh.walletwizzard.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class AccountBlockTest {

    @Test
    void aBlockOnlyCountsUntilItEnds() {
        User u = new User();
        assertThat(u.isBlocked()).isFalse();
        u.setBlockedUntil(Instant.now().plus(Duration.ofHours(1)));
        assertThat(u.isBlocked()).isTrue();
        u.setBlockedUntil(Instant.now().minusSeconds(1));
        assertThat(u.isBlocked()).isFalse();
    }

    @Test
    void messageSaysUntilWhenAndWhy() {
        String m = AccountBlockedException.message(Instant.parse("2026-12-22T06:30:00Z"), "suspicious activity");
        assertThat(m).contains("paused until 22 Dec 2026, 12:00 PM").contains("(suspicious activity)").contains("support@walletwizzard.in");
        assertThat(AccountBlockedException.message(AdminController.INDEFINITE, null)).startsWith("Your account is paused.");
    }

    @Test
    void adminNeedsTheKey() {
        var noKey = new AdminController(mock(JdbcTemplate.class), "", new com.moksh.walletwizzard.config.RateLimitFilter());
        assertThatThrownBy(() -> noKey.status("anything", "a@b.c")).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(404));
        var withKey = new AdminController(mock(JdbcTemplate.class), "s3cret", new com.moksh.walletwizzard.config.RateLimitFilter());
        assertThatThrownBy(() -> withKey.status("wrong", "a@b.c")).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode().value()).isEqualTo(403));
    }
}
