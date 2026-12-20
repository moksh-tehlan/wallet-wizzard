package com.moksh.walletwizzard.config;

import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Public privacy policy and terms (linked from the app and the Play Store listing). */
@RestController
public class LegalController {

    @GetMapping("/privacy")
    public ResponseEntity<String> privacy() throws IOException {
        return page("legal/privacy.html");
    }

    @GetMapping("/terms")
    public ResponseEntity<String> terms() throws IOException {
        return page("legal/terms.html");
    }

    private static ResponseEntity<String> page(String path) throws IOException {
        String html = new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        return ResponseEntity.ok().contentType(MediaType.TEXT_HTML).cacheControl(CacheControl.maxAge(Duration.ofHours(1))).body(html);
    }
}
