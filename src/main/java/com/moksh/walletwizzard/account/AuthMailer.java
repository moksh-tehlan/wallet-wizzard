package com.moksh.walletwizzard.account;

import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * Sends account emails (verification and password-reset codes). Uses SMTP when spring.mail.host is set
 * (e.g. AWS SES); otherwise only logs that a code was sent, with the code, for local development.
 */
@Slf4j
@Component
public class AuthMailer {

    private final ObjectProvider<JavaMailSender> mail;
    private final String host;
    private final String from;

    public AuthMailer(ObjectProvider<JavaMailSender> mail,
                      @Value("${spring.mail.host:}") String host,
                      @Value("${app.mail.from:WalletWizzard <no-reply@walletwizzard.in>}") String from) {
        this.mail = mail;
        this.host = host;
        this.from = from;
    }

    public void sendCode(String to, String name, String code, boolean reset) {
        String subject = reset ? code + " is your WalletWizzard reset code" : code + " is your WalletWizzard verification code";
        String intro = reset ? "Use this code to set a new password:" : "Use this code to confirm your email:";
        String text = "Hi %s,%n%n%s%n%n    %s%n%nIt expires in 15 minutes. If you didn't ask for this, you can ignore this email.%n%n— WalletWizzard"
                .formatted(name == null || name.isBlank() ? "there" : name, intro, code);
        String html = """
                <div style="font-family:-apple-system,Segoe UI,Roboto,sans-serif;max-width:480px;margin:auto;padding:24px;color:#1a1a1a">
                  <p>Hi %s,</p><p>%s</p>
                  <p style="font-size:32px;font-weight:700;letter-spacing:8px;margin:24px 0">%s</p>
                  <p style="color:#666">It expires in 15 minutes. If you didn't ask for this, you can ignore this email.</p>
                  <p style="color:#666">— WalletWizzard</p>
                </div>""".formatted(escape(name == null || name.isBlank() ? "there" : name), intro, code);
        JavaMailSender sender = mail.getIfAvailable();
        if (host.isBlank() || sender == null) {
            log.warn("Email not configured: {} code for {} is {}", reset ? "reset" : "verification", to, code);
            return;
        }
        try {
            MimeMessage m = sender.createMimeMessage();
            MimeMessageHelper h = new MimeMessageHelper(m, true, "UTF-8");
            h.setFrom(from);
            h.setTo(to);
            h.setSubject(subject);
            h.setText(text, html);
            sender.send(m);
        } catch (Exception e) {
            log.error("Couldn't send {} email to {}", reset ? "reset" : "verification", to, e);
        }
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
