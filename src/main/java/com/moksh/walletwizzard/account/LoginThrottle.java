package com.moksh.walletwizzard.account;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** After 5 wrong passwords for an email within 15 minutes, sign-in for it pauses until the oldest one is 15 minutes old. */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    /** Minutes until sign-in is allowed again for [email], or 0 when it's allowed now. */
    public long lockedForMinutes(String email, Instant now) {
        Deque<Instant> f = failures.get(key(email));
        if (f == null) return 0;
        synchronized (f) {
            while (!f.isEmpty() && f.peekFirst().isBefore(now.minus(WINDOW))) f.pollFirst();
            if (f.size() < MAX_FAILURES) return 0;
            return Math.max(1, Duration.between(now, f.peekFirst().plus(WINDOW)).toMinutes() + 1);
        }
    }

    public void failed(String email, Instant now) {
        Deque<Instant> f = failures.computeIfAbsent(key(email), k -> new ArrayDeque<>());
        synchronized (f) { f.addLast(now); }
    }

    public void succeeded(String email) {
        failures.remove(key(email));
    }

    private static String key(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
