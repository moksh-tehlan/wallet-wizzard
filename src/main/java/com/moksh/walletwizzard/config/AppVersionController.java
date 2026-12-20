package com.moksh.walletwizzard.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Which app builds may still be used. Below {@code minimum} the app blocks and asks to update (e.g. a server change
 * it can't handle, or a serious bug); below {@code latest} it offers the update once. Both are Android version codes,
 * set through APP_MIN_VERSION / APP_LATEST_VERSION, so forcing or nudging an update needs no app release.
 */
@RestController
public class AppVersionController {

    public record AppVersion(int minimum, int latest, String message) {}

    private final AppVersion version;

    public AppVersionController(
            @Value("${app.release.minimum:1}") int minimum,
            @Value("${app.release.latest:0}") int latest,
            @Value("${app.release.message:}") String message) {
        this.version = new AppVersion(minimum, Math.max(minimum, latest), message.isBlank() ? null : message);
    }

    @GetMapping("/api/app/version")
    public AppVersion version() {
        return version;
    }
}
