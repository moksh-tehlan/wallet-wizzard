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

    @Value("${app.jwt.expiration:86400}")
    private long jwtExpiration;

    // Refresh tokens last 30 days
    private static final long REFRESH_EXPIRATION = 86400L * 30;

    private static final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Transactional
    public AuthResponse register(String email, String name, String password) {
        // Use SECURITY DEFINER function to check for existing email regardless of RLS context
        UUID existing = (UUID) em.createNativeQuery(
                "SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.toLowerCase())
                .getSingleResultOrNull();
        if (existing != null) {
            throw new com.moksh.walletwizzard.exception.InvalidInputException("Email already registered.");
        }
        User user = User.builder()
                .email(email)
                .name(name)
                .passwordHash(passwordEncoder.encode(password))
                .build();
        user = userRepository.save(user);
        // Registration has no signed-in user, so RLS would reject the new user's default accounts.
        // Act as the new user for the rest of this transaction (is_local = true), like authenticate() does.
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, true)")
                .setParameter("uid", user.getId().toString())
                .getSingleResult();
        accountSeeder.seedDefaultAccounts(user);
        log.info("Registered new user {} ({})", email, user.getId());
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName());
    }

    @Transactional(readOnly = true)
    public AuthResponse authenticate(String email, String password) {
        // find_user_id_by_email is SECURITY DEFINER — bypasses RLS to look up UUID by email
        UUID userId = (UUID) em.createNativeQuery(
                "SELECT find_user_id_by_email(:email)")
                .setParameter("email", email.toLowerCase())
                .getSingleResultOrNull();
        if (userId == null) {
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password.");
        }
        // Set the session variable directly so RLS allows the subsequent findById on the same connection
        em.createNativeQuery("SELECT set_config('app.current_user_id', :uid, false)")
                .setParameter("uid", userId.toString())
                .getSingleResult();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password."));
        if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new com.moksh.walletwizzard.exception.AuthenticationException("Invalid email or password.");
        }
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName());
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
        return AuthResponse.of(generateToken(user), generateRefreshToken(user), jwtExpiration, user.getId(), user.getEmail(), user.getName());
    }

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
