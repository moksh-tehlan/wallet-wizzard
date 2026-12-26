package com.moksh.walletwizzard.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Keeps any one person or machine from flooding the API: per signed-in user for everything, and per IP for the
 * signed-out doors (sign-up, sign-in, emailed codes, admin). Over a limit the answer is 429 with Retry-After.
 * Whoever trips one of those doors' limits again and again ({@link #STRIKES} times in {@link #STRIKE_WINDOW}) is cooled off for
 * {@link #COOL_OFF}. Counts are kept in memory (one server), so a deploy resets them.
 */
@Slf4j
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    /** [strikes]: hitting this limit counts towards a cool-off (only the signed-out doors abuse comes through). */
    record Rule(String name, int limit, Duration window, boolean perIp, boolean strikes, java.util.function.Predicate<HttpServletRequest> applies) {}

    static final int STRIKES = 5;
    static final Duration STRIKE_WINDOW = Duration.ofMinutes(10);
    static final Duration COOL_OFF = Duration.ofHours(1);

    private static boolean post(HttpServletRequest r, String path) {
        return "POST".equals(r.getMethod()) && path.equals(r.getRequestURI());
    }

    /** Checked in order; every rule that applies must allow the request. */
    static final List<Rule> RULES = List.of(
            new Rule("register", 10, Duration.ofHours(1), true, true, r -> post(r, "/api/auth/register")),
            new Rule("login", 30, Duration.ofMinutes(15), true, true, r -> post(r, "/api/auth/login")),
            new Rule("codes", 20, Duration.ofMinutes(15), true, true, r -> post(r, "/api/auth/forgot-password") || post(r, "/api/auth/reset-password")
                    || post(r, "/api/auth/verify-email") || post(r, "/api/auth/resend-verification")),
            new Rule("admin", 10, Duration.ofMinutes(15), true, true, r -> r.getRequestURI().startsWith("/api/admin/")),
            new Rule("signed-out", 300, Duration.ofMinutes(1), true, false, r -> currentUser() == null),
            // A signed-in person using the app normally: one tap can mean a dozen requests (every open screen
            // refreshes), so this only stops scripts. It never earns a cool-off; the minute window is enough.
            new Rule("user", 600, Duration.ofMinutes(1), false, false, r -> currentUser() != null)
    );

    private static final class Window {
        long start;
        int count;
    }

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> strikes = new ConcurrentHashMap<>();
    private final Map<String, Long> cooledUntil = new ConcurrentHashMap<>();
    private final AtomicLong seen = new AtomicLong();
    private volatile boolean warnedNoClientIp;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/") || "/api/app/version".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long now = System.currentTimeMillis();
        if (seen.incrementAndGet() % 1000 == 0) sweep(now);
        String ip = clientIp(request);
        String user = currentUser();
        for (String who : new String[]{user == null ? null : "u:" + user, ip == null ? null : "ip:" + ip}) {
            Long until = who == null ? null : cooledUntil.get(who);
            if (until != null && until > now) {
                reject(response, (until - now) / 1000, "Too many requests. Please wait a while and try again.");
                return;
            }
        }
        for (Rule rule : RULES) {
            if (!rule.applies().test(request)) continue;
            String who = rule.perIp() ? (ip == null ? null : "ip:" + ip) : "u:" + user;
            if (who == null) continue; // no trustworthy client address (see clientIp): skip the per-IP rule
            Window w = windows.computeIfAbsent(rule.name() + "|" + who, k -> new Window());
            long retryAfter;
            synchronized (w) {
                if (now - w.start >= rule.window().toMillis()) { w.start = now; w.count = 0; }
                if (++w.count <= rule.limit()) continue;
                retryAfter = Math.max(1, (w.start + rule.window().toMillis() - now) / 1000);
            }
            if (rule.strikes()) strike(who, now);
            log.warn("Rate limit '{}' hit by {}", rule.name(), who);
            reject(response, retryAfter, "Too many requests. Try again in " + human(retryAfter) + ".");
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Admin: forgets every count, strike and cool-off for a user id and/or an IP, so they're let straight back in.
     * Returns what was cleared (rule windows and cool-offs), for the admin's answer.
     */
    public Map<String, Object> clear(String userId, String ip) {
        java.util.List<String> who = new java.util.ArrayList<>();
        if (userId != null) who.add("u:" + userId);
        if (ip != null && !ip.isBlank()) who.add("ip:" + ip.trim());
        int windowsCleared = 0, coolOffsCleared = 0;
        for (String w : who) {
            int before = windows.size();
            windows.keySet().removeIf(k -> k.endsWith("|" + w));
            windowsCleared += before - windows.size();
            strikes.remove(w);
            if (cooledUntil.remove(w) != null) coolOffsCleared++;
        }
        if (!who.isEmpty()) log.warn("ADMIN cleared rate limits for {}", who);
        return Map.of("cleared", who, "counters", windowsCleared, "coolOffs", coolOffsCleared);
    }

    /** Admin: who is cooled off right now, and until when (epoch millis). */
    public Map<String, Long> coolOffs() {
        long now = System.currentTimeMillis();
        var out = new java.util.TreeMap<String, Long>();
        cooledUntil.forEach((k, v) -> { if (v > now) out.put(k, v); });
        return out;
    }

    /** Repeated hits within the strike window earn a cool-off for that user/IP. */
    private void strike(String who, long now) {
        Deque<Long> d = strikes.computeIfAbsent(who, k -> new ArrayDeque<>());
        synchronized (d) {
            d.addLast(now);
            while (!d.isEmpty() && d.peekFirst() < now - STRIKE_WINDOW.toMillis()) d.pollFirst();
            if (d.size() >= STRIKES) {
                cooledUntil.put(who, now + COOL_OFF.toMillis());
                d.clear();
                log.warn("Cooling off {} for {} after repeated rate-limit hits", who, COOL_OFF);
            }
        }
    }

    private void reject(HttpServletResponse response, long retryAfterSeconds, String message) throws IOException {
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setContentType("application/problem+json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\""
                + message.replace("\"", "'") + "\"}");
    }

    private static String human(long seconds) {
        if (seconds < 90) return seconds + " seconds";
        long minutes = (seconds + 59) / 60;
        return minutes + " minute" + (minutes == 1 ? "" : "s");
    }

    private static String currentUser() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt ? jwt.getName() : null;
    }

    /**
     * The caller's address (X-Forwarded-For from nginx is already applied by forward-headers-strategy). A loopback
     * address means the proxy didn't say who the caller is: then per-IP limits would lump everyone together, so
     * they're skipped rather than lock out every new user.
     */
    private String clientIp(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        try {
            if (addr == null || InetAddress.getByName(addr).isLoopbackAddress()) {
                if (!warnedNoClientIp) { warnedNoClientIp = true; log.warn("No client IP behind the proxy: per-IP rate limits are off"); }
                return null;
            }
        } catch (java.net.UnknownHostException e) {
            return null;
        }
        return addr;
    }

    private void sweep(long now) {
        long longest = RULES.stream().mapToLong(r -> r.window().toMillis()).max().orElse(0);
        windows.entrySet().removeIf(e -> now - e.getValue().start > longest);
        cooledUntil.entrySet().removeIf(e -> e.getValue() <= now);
        strikes.entrySet().removeIf(e -> { synchronized (e.getValue()) { return e.getValue().isEmpty() || e.getValue().peekLast() < now - STRIKE_WINDOW.toMillis(); } });
    }
}
