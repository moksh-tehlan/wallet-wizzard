package com.moksh.walletwizzard.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.auth.oauth2.GoogleCredentials;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Checks Google Play subscriptions with the Play Developer API (subscriptionsv2) and turns them into Pro time.
 * Needs a Play Console service account (GOOGLE_PLAY_SERVICE_ACCOUNT_JSON, raw JSON or base64).
 */
@Slf4j
@Component
public class PlayBilling {

    private static final String API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/";
    private static final String GRANTED_FOREVER = "2099-01-01T00:00:00Z";
    /** States in which the subscriber keeps Pro until the expiry time. */
    private static final Set<String> ENTITLED = Set.of("SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD", "SUBSCRIPTION_STATE_CANCELED");

    private final JdbcTemplate jdbc;
    private final String packageName;
    private final GoogleCredentials credentials;
    private final RestClient http = RestClient.create();
    private final ObjectMapper json = new ObjectMapper();

    public PlayBilling(JdbcTemplate jdbc,
                       @Value("${app.play.package:com.moksh.walletwizzard}") String packageName,
                       @Value("${app.play.service-account-json:}") String serviceAccount) {
        this.jdbc = jdbc;
        this.packageName = packageName;
        this.credentials = load(serviceAccount);
    }

    /** Tag the app attaches to a purchase (obfuscatedAccountId) so a token can't be replayed on another account. */
    public static String accountTag(UUID user) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(user.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Verifies a purchase with Google, records it, acknowledges it, and updates the user's Pro time. */
    public void verify(UUID user, String token) {
        UUID owner = jdbc.queryForObject("SELECT play_purchase_owner(?)", UUID.class, token);
        if (owner != null && !owner.equals(user)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This purchase belongs to another WalletWizzard account.");
        }
        JsonNode sub = fetch(token);
        String tag = sub.path("externalAccountIdentifiers").path("obfuscatedExternalAccountId").asText("");
        if (!tag.isEmpty() && !tag.equals(accountTag(user))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This purchase belongs to another WalletWizzard account.");
        }
        record(user, token, sub);
        if ("ACKNOWLEDGEMENT_STATE_PENDING".equals(sub.path("acknowledgementState").asText())) acknowledge(token, sub);
    }

    /** When Pro has run out but a subscription exists, ask Google again (at most every 6 hours): it may have renewed. */
    public void recheckIfLapsed(UUID user) {
        if (credentials == null) return;
        List<String> stale = jdbc.queryForList("""
                SELECT p.purchase_token FROM play_purchases p JOIN users u ON u.id = p.user_id
                WHERE p.user_id = ? AND (u.pro_until IS NULL OR u.pro_until < now())
                  AND p.checked_at < now() - interval '6 hours'
                ORDER BY p.expires_at DESC NULLS LAST LIMIT 1""", String.class, user);
        for (String token : stale) {
            try {
                record(user, token, fetch(token));
            } catch (RuntimeException e) {
                log.warn("Play recheck failed for {}: {}", user, e.toString());
            }
        }
    }

    private void record(UUID user, String token, JsonNode sub) {
        String state = sub.path("subscriptionState").asText("UNKNOWN");
        JsonNode item = sub.path("lineItems").path(0);
        Instant expires = item.hasNonNull("expiryTime") ? Instant.parse(item.get("expiryTime").asText()) : null;
        boolean renewing = item.path("autoRenewingPlan").path("autoRenewEnabled").asBoolean(false);
        String product = item.path("productId").asText("pro");
        Instant entitledUntil = ENTITLED.contains(state) ? expires : null;
        jdbc.update("""
                INSERT INTO play_purchases (user_id, purchase_token, product_id, state, expires_at, auto_renewing, checked_at)
                VALUES (?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (purchase_token) DO UPDATE SET state = EXCLUDED.state, expires_at = EXCLUDED.expires_at,
                    auto_renewing = EXCLUDED.auto_renewing, product_id = EXCLUDED.product_id, checked_at = now()""",
                user, token, product, state, entitledUntil == null ? null : java.sql.Timestamp.from(entitledUntil), renewing);
        // Pro lasts as long as the best subscription; time granted for good (early accounts) is never cut short.
        jdbc.update("""
                UPDATE users SET pro_until = (SELECT max(expires_at) FROM play_purchases WHERE user_id = ?)
                WHERE id = ? AND (pro_until IS NULL OR pro_until < ?::timestamptz)""", user, user, GRANTED_FOREVER);
        log.info("Play subscription for {}: {} until {}", user, state, expires);
    }

    private JsonNode fetch(String token) {
        if (credentials == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Purchases can't be checked right now. Try again later.");
        }
        try {
            String body = http.get().uri(API + packageName + "/purchases/subscriptionsv2/tokens/" + token)
                    .header("Authorization", "Bearer " + accessToken()).retrieve().body(String.class);
            return json.readTree(body);
        } catch (RestClientResponseException e) {
            log.warn("Play verify failed: {} {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Google Play didn't recognise this purchase.");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Play verify failed: {}", e.toString());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Couldn't reach Google Play. Try again in a moment.");
        }
    }

    private void acknowledge(String token, JsonNode sub) {
        String product = sub.path("lineItems").path(0).path("productId").asText();
        try {
            http.post().uri(API + packageName + "/purchases/subscriptions/" + product + "/tokens/" + token + ":acknowledge")
                    .header("Authorization", "Bearer " + accessToken()).body("{}")
                    .header("Content-Type", "application/json").retrieve().toBodilessEntity();
        } catch (Exception e) {
            // Unacknowledged purchases are refunded after 3 days; the app retries verification on its next start.
            log.warn("Play acknowledge failed: {}", e.toString());
        }
    }

    private String accessToken() throws java.io.IOException {
        credentials.refreshIfExpired();
        return credentials.getAccessToken().getTokenValue();
    }

    private static GoogleCredentials load(String serviceAccount) {
        if (serviceAccount == null || serviceAccount.isBlank()) {
            log.info("Google Play billing not configured: purchases can't be verified");
            return null;
        }
        try {
            String raw = serviceAccount.trim().startsWith("{") ? serviceAccount
                    : new String(Base64.getDecoder().decode(serviceAccount.trim()), StandardCharsets.UTF_8);
            return GoogleCredentials.fromStream(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)))
                    .createScoped("https://www.googleapis.com/auth/androidpublisher");
        } catch (Exception e) {
            log.error("GOOGLE_PLAY_SERVICE_ACCOUNT_JSON is not a valid service-account key", e);
            return null;
        }
    }
}
