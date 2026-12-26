package com.moksh.walletwizzard.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    private final RateLimitFilter filter = new RateLimitFilter();

    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    private int call(String method, String path, String ip) throws Exception {
        var req = new MockHttpServletRequest(method, path);
        req.setRequestURI(path);
        req.setRemoteAddr(ip);
        var res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    private void signedInAs(String user) {
        Jwt jwt = Jwt.withTokenValue("t").header("alg", "none").subject(user).issuedAt(Instant.now()).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @Test
    void signUpsArePerIp() throws Exception {
        for (int i = 0; i < 10; i++) assertThat(call("POST", "/api/auth/register", "203.0.113.5")).isEqualTo(200);
        assertThat(call("POST", "/api/auth/register", "203.0.113.5")).isEqualTo(429);
        assertThat(call("POST", "/api/auth/register", "203.0.113.6")).isEqualTo(200); // someone else is unaffected
    }

    @Test
    void signedInUsersGet600AMinute() throws Exception {
        signedInAs("11111111-1111-1111-1111-111111111111");
        for (int i = 0; i < 600; i++) assertThat(call("GET", "/api/accounts", "203.0.113.7")).isEqualTo(200);
        assertThat(call("GET", "/api/accounts", "203.0.113.7")).isEqualTo(429);
        signedInAs("22222222-2222-2222-2222-222222222222");
        assertThat(call("GET", "/api/accounts", "203.0.113.7")).isEqualTo(200);
    }

    @Test
    void repeatOffendersAreCooledOffEverywhere() throws Exception {
        for (int i = 0; i < 30; i++) call("POST", "/api/auth/login", "203.0.113.8");
        for (int i = 0; i < RateLimitFilter.STRIKES; i++) assertThat(call("POST", "/api/auth/login", "203.0.113.8")).isEqualTo(429);
        // Now even an unrelated endpoint is refused for that address.
        assertThat(call("POST", "/api/auth/forgot-password", "203.0.113.8")).isEqualTo(429);
    }

    @Test
    void withoutARealClientAddressPerIpLimitsAreSkipped() throws Exception {
        // Behind a proxy that doesn't forward the caller's address everyone looks like 127.0.0.1: don't lump them together.
        for (int i = 0; i < 50; i++) assertThat(call("POST", "/api/auth/register", "127.0.0.1")).isEqualTo(200);
    }

    @Test
    void versionCheckIsNeverLimited() throws Exception {
        for (int i = 0; i < 400; i++) assertThat(call("GET", "/api/app/version", "203.0.113.9")).isEqualTo(200);
    }

    @Test
    void adminClearLetsACooledOffAddressBackIn() throws Exception {
        for (int i = 0; i < 30 + RateLimitFilter.STRIKES; i++) call("POST", "/api/auth/login", "203.0.113.10");
        assertThat(filter.coolOffs()).containsKey("ip:203.0.113.10");
        assertThat(call("POST", "/api/auth/login", "203.0.113.10")).isEqualTo(429);
        filter.clear(null, "203.0.113.10");
        assertThat(filter.coolOffs()).isEmpty();
        assertThat(call("POST", "/api/auth/login", "203.0.113.10")).isEqualTo(200);
    }

    @Test
    void aBusySignedInUserIsNeverCooledOff() throws Exception {
        signedInAs("33333333-3333-3333-3333-333333333333");
        for (int i = 0; i < 600 + 20; i++) call("GET", "/api/accounts", "203.0.113.11");
        assertThat(filter.coolOffs()).isEmpty(); // only the minute window applies; nothing lasts an hour
    }
}
