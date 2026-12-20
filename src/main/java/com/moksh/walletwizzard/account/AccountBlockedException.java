package com.moksh.walletwizzard.account;

import com.moksh.walletwizzard.entity.User;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** The account is paused (see {@link User#isBlocked()}): answered 403 with the reason and header {@link #HEADER}. */
public class AccountBlockedException extends RuntimeException {

    /** On every "account paused" response, so the app can sign out without reading the body. */
    public static final String HEADER = "X-Account-Blocked";

    public AccountBlockedException(User user) {
        super(message(user.getBlockedUntil(), user.getBlockedReason()));
    }

    public static String message(Instant until, String reason) {
        boolean indefinite = until == null || until.isAfter(Instant.now().plus(java.time.Duration.ofDays(3650)));
        String when = indefinite ? "" : " until " + DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a")
                .format(until.atZone(ZoneId.of("Asia/Kolkata")));
        String why = reason == null || reason.isBlank() ? "" : " (" + reason.trim() + ")";
        return "Your account is paused" + when + why + ". If you think this is a mistake, write to support@walletwizzard.in.";
    }
}
