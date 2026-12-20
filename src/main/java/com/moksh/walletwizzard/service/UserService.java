package com.moksh.walletwizzard.service;

import com.moksh.walletwizzard.api.auth.AuthResponse;
import com.moksh.walletwizzard.dto.UserRegistrationRequest;
import com.moksh.walletwizzard.entity.User;
import com.moksh.walletwizzard.init.DefaultAccountSeeder;
import com.moksh.walletwizzard.repository.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import org.springframework.security.oauth2.jwt.JwtDecoder;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final DefaultAccountSeeder accountSeeder;
    private final JwtEncoder jwtEncoder;
    private final com.moksh.walletwizzard.config.JwtConfig jwtConfig;
    private final EntityManager em;
    private final com.moksh.walletwizzard.account.AuthCodes codes;
    private final com.moksh.walletwizzard.account.AuthMailer mailer;
    private final com.moksh.walletwizzard.account.LoginThrottle throttle;
    private final com.moksh.walletwizzard.plan.Plans plans;

    @Value("${app.jwt.expiration:3600}")
    private long jwtExpiration;

    // Refresh tokens last 30 days
    private static final long REFRESH_EXPIRATION = 86400L * 30;

    private static final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Transactional
    public AuthResponse register(String email, String name, String password) {
        checkPassword(password);
        // Use SECURITY DEFINER function to check for existing email regardless of RLS context
        UUID existing = (UUID) em.createNativeQuery(
                "SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.toLowerCase())
                .getSingleResultOrNull();
        if (existing != null) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("Email already registered.");
        }
        User user = User.builder()
                .email(email.trim().toLowerCase())
                .name(name.trim())
                .passwordHash(passwordEncoder.encode(password))
                .build();
        user = userRepository.save(user);
        // Registration has no signed-in user, so RLS would reject the new user's default accounts.
        // Act as the new user for the rest of this transaction (is_local = true), like authenticate() does.
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, true)")
                .setParameter("uid", user.getId().toString())
                .getSingleResult();
        accountSeeder.seedDefaultAccounts(user);
        plans.startTrial(user.getId());
        mailer.sendCode(user.getEmail(), user.getName(), codes.issue(user.getId(), com.moksh.walletwizzard.account.AuthCodes.Purpose.VERIFY_EMAIL), false);
        log.info("Registered new user {} ({})", email, user.getId());
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName(), user.isEmailVerified());
    }

    @Transactional(readOnly = true)
    public AuthResponse authenticate(String email, String password) {
        long wait = throttle.lockedForMinutes(email, Instant.now());
        if (wait > 0) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "Too many wrong passwords. Try again in " + wait + " minute" + (wait == 1 ? "" : "s") + ", or reset your password.");
        }
        // find_user_id_by_email is SECURITY DEFINER — bypasses RLS to look up UUID by email
        UUID userId = (UUID) em.createNativeQuery(
                "SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.toLowerCase())
                .getSingleResultOrNull();
        if (userId == null) {
            throttle.failed(email, Instant.now());
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password.");
        }
        // Set the session variable directly so RLS allows the subsequent findById on the same connection
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, false)")
                .setParameter("uid", userId.toString())
                .getSingleResult();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password."));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throttle.failed(email, Instant.now());
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password.");
        }
        throttle.succeeded(email);
        if (user.isBlocked()) throw new com.moksh.walletwizzard.account.AccountBlockedException(user);
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName(), user.isEmailVerified());
    }

    @Transactional(readOnly = true)
    public AuthResponse refresh(String refreshToken) {
        org.springframework.security.oauth2.jwt.Jwt jwt;
        try {
            jwt = jwtConfig.apiJwtDecoder().decode(refreshToken);
        } catch (Exception e) {
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Invalid or expired refresh token.");
        }
        if (!"refresh".equals(jwt.getClaimAsString("type"))) {
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Not a refresh token.");
        }
        UUID userId = UUID.fromString(jwt.getSubject());
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, false)")
                .setParameter("uid", userId.toString())
                .getSingleResult();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.moksh.walletwizzard.exception.AuthenticationException("User not found."));
        Object sv = jwt.getClaim("sv");
        if (sv != null && ((Number) sv).intValue() != user.getSessionVersion()) {
            throw new com.moksh.walletwizzard.exception.AuthenticationException("You were signed out. Please sign in again.");
        }
        if (user.isBlocked()) throw new com.moksh.walletwizzard.account.AccountBlockedException(user);
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName(), user.isEmailVerified());
    }

    // ── Email verification, password reset, profile ─────────────────────────

    private static final long RESEND_AFTER_SECONDS = 60;
    static final int MIN_PASSWORD = 8;

    private User current() {
        UUID id = com.moksh.walletwizzard.config.TenantContext.getCurrentUser();
        return userRepository.findById(id).orElseThrow(() -> new com.moksh.walletwizzard.exception.AuthenticationException("Please sign in again."));
    }

    private void actAs(UUID userId) {
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, true)").setParameter("uid", userId.toString()).getSingleResult();
    }

    @Transactional
    public void verifyEmail(String code) {
        User user = current();
        if (user.isEmailVerified()) return;
        if (!codes.consume(user.getId(), com.moksh.walletwizzard.account.AuthCodes.Purpose.VERIFY_EMAIL, code)) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("That code is wrong or has expired. Ask for a new one.");
        }
        user.setEmailVerified(true);
    }

    @Transactional
    public void resendVerification() {
        User user = current();
        if (user.isEmailVerified()) return;
        Long since = codes.secondsSinceLast(user.getId(), com.moksh.walletwizzard.account.AuthCodes.Purpose.VERIFY_EMAIL);
        if (since != null && since < RESEND_AFTER_SECONDS) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,
                    "Wait " + (RESEND_AFTER_SECONDS - since) + " seconds before asking for another code.");
        }
        mailer.sendCode(user.getEmail(), user.getName(), codes.issue(user.getId(), com.moksh.walletwizzard.account.AuthCodes.Purpose.VERIFY_EMAIL), false);
    }

    /** Always succeeds from the outside, so nobody can tell which emails have accounts. */
    @Transactional
    public void forgotPassword(String email) {
        UUID userId = (UUID) em.createNativeQuery("SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.trim().toLowerCase()).getSingleResultOrNull();
        if (userId == null) return;
        actAs(userId);
        Long since = codes.secondsSinceLast(userId, com.moksh.walletwizzard.account.AuthCodes.Purpose.RESET_PASSWORD);
        if (since != null && since < RESEND_AFTER_SECONDS) return;
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) return;
        mailer.sendCode(user.getEmail(), user.getName(), codes.issue(userId, com.moksh.walletwizzard.account.AuthCodes.Purpose.RESET_PASSWORD), true);
    }

    /** Sets a new password with an emailed code; every other device is signed out. Returns a fresh session. */
    @Transactional
    public AuthResponse resetPassword(String email, String code, String newPassword) {
        UUID userId = (UUID) em.createNativeQuery("SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.trim().toLowerCase()).getSingleResultOrNull();
        if (userId == null) throw new com.moksh.walletwizzard.exception.InvalidInputException("That code is wrong or has expired. Ask for a new one.");
        actAs(userId);
        if (!codes.consume(userId, com.moksh.walletwizzard.account.AuthCodes.Purpose.RESET_PASSWORD, code)) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("That code is wrong or has expired. Ask for a new one.");
        }
        User user = userRepository.findById(userId).orElseThrow();
        checkPassword(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setEmailVerified(true); // they just proved they read this inbox
        user.setSessionVersion(user.getSessionVersion() + 1);
        throttle.succeeded(email);
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName(), user.isEmailVerified());
    }

    /** Needs the current password; signs out other devices and returns a fresh session for this one. */
    @Transactional
    public AuthResponse changePassword(String currentPassword, String newPassword) {
        User user = current();
        if (user.getPasswordHash() == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("Your current password isn't right.");
        }
        checkPassword(newPassword);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setSessionVersion(user.getSessionVersion() + 1);
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName(), user.isEmailVerified());
    }

    @Transactional
    public User updateProfile(String name) {
        User user = current();
        if (name != null && !name.isBlank()) user.setName(name.trim());
        return user;
    }

    /** Every device (this one too) has to sign in again once its access token runs out. */
    @Transactional
    public void signOutEverywhere() {
        User user = current();
        user.setSessionVersion(user.getSessionVersion() + 1);
    }

    /** True when [password] is this user's password (before deleting the account, say). */
    @Transactional(readOnly = true)
    public boolean passwordMatches(String password) {
        User user = current();
        return user.getPasswordHash() != null && password != null && passwordEncoder.matches(password, user.getPasswordHash());
    }

    static void checkPassword(String p) {
        if (p == null || p.length() < MIN_PASSWORD) throw new com.moksh.walletwizzard.exception.InvalidInputException("Use at least " + MIN_PASSWORD + " characters.");
        if (p.chars().allMatch(Character::isDigit) || p.chars().allMatch(Character::isLetter)) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("Mix letters with numbers or symbols.");
        }
        if (COMMON.contains(p.toLowerCase())) throw new com.moksh.walletwizzard.exception.InvalidInputException("That password is too common. Pick another.");
    }

    private static final java.util.Set<String> COMMON = java.util.Set.of(
            "password1", "password123", "passw0rd", "qwerty123", "abc12345", "abcd1234", "iloveyou1", "welcome1", "admin123", "letmein1", "12345678a", "india123");

    private String generateToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getId().toString())
                .claim("email", user.getEmail())
                .claim("name", user.getName())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(jwtExpiration))
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private String generateRefreshToken(User user) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(user.getId().toString())
                .claim("type", "refresh")
                .claim("sv", user.getSessionVersion())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(REFRESH_EXPIRATION))
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    /**
     * Atomically inserts the user if they don't exist (ON CONFLICT DO NOTHING),
     * then loads and returns the managed entity. Safe under concurrent first-login
     * requests — whichever thread wins the DB race, both end up with the same row.
     */
    @Transactional
    public User findOrCreate(UserRegistrationRequest request) {
        userRepository.insertIfAbsent(request.userId(), request.email(), request.name());
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new IllegalStateException(
                        "User not found after upsert — this should never happen"));
        accountSeeder.seedDefaultAccounts(user);
        return user;
    }
}
