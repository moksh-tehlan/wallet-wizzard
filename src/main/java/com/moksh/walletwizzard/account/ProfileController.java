package com.moksh.walletwizzard.account;

import com.moksh.walletwizzard.api.auth.AuthResponse;
import com.moksh.walletwizzard.exception.InvalidInputException;
import com.moksh.walletwizzard.service.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

/** Your account: verify email, reset or change the password, edit the profile, sign out everywhere, export, delete. */
@RestController
public class ProfileController {

    public record CodeRequest(@NotBlank String code) {}
    public record EmailRequest(@NotBlank @Email String email) {}
    public record ResetRequest(@NotBlank @Email String email, @NotBlank String code, @NotBlank String newPassword) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank String newPassword) {}
    public record ProfileRequest(@Size(min = 1, max = 80) String name) {}
    public record PasswordRequest(@NotBlank String password) {}
    public record Profile(String email, String name, boolean emailVerified, String currency) {}

    private final UserService users;
    private final AccountData data;

    public ProfileController(UserService users, AccountData data) {
        this.users = users;
        this.data = data;
    }

    @PostMapping("/api/auth/verify-email")
    public ResponseEntity<Void> verify(@Valid @RequestBody CodeRequest r) {
        users.verifyEmail(r.code());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/auth/resend-verification")
    public ResponseEntity<Void> resend() {
        users.resendVerification();
        return ResponseEntity.noContent().build();
    }

    /** Public. Always 204, whether or not the email has an account. */
    @PostMapping("/api/auth/forgot-password")
    public ResponseEntity<Void> forgot(@Valid @RequestBody EmailRequest r) {
        users.forgotPassword(r.email());
        return ResponseEntity.noContent().build();
    }

    /** Public. Signs in with the new password. */
    @PostMapping("/api/auth/reset-password")
    public AuthResponse reset(@Valid @RequestBody ResetRequest r) {
        return users.resetPassword(r.email(), r.code(), r.newPassword());
    }

    @PostMapping("/api/auth/change-password")
    public AuthResponse changePassword(@Valid @RequestBody ChangePasswordRequest r) {
        return users.changePassword(r.currentPassword(), r.newPassword());
    }

    @PostMapping("/api/auth/logout-all")
    public ResponseEntity<Void> logoutAll() {
        users.signOutEverywhere();
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/account/profile")
    public Profile updateProfile(@Valid @RequestBody ProfileRequest r) {
        var u = users.updateProfile(r.name());
        return new Profile(u.getEmail(), u.getName(), u.isEmailVerified(), u.getCurrency());
    }

    /** Everything you have, as a JSON file. */
    @GetMapping("/api/account/export")
    public ResponseEntity<Map<String, Object>> export() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"walletwizzard-" + LocalDate.now() + ".json\"")
                .body(data.export());
    }

    /** Deletes the account and all its data. Needs the password again. */
    @PostMapping("/api/account/delete")
    public ResponseEntity<Void> delete(@Valid @RequestBody PasswordRequest r) {
        if (!users.passwordMatches(r.password())) throw new InvalidInputException("That password isn't right.");
        data.deleteEverything();
        return ResponseEntity.noContent().build();
    }
}
