package com.gym.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Transactional email delivery.
 *
 * When SMTP is configured ({@code spring.mail.host}) messages are sent for real. Otherwise
 * (local development) they are written to the log. Secret links and tokens are only ever
 * logged when {@code app.mail.log-links=true}, which is enabled exclusively in the dev
 * profile, so production logs never contain password-reset or invitation credentials.
 */
@Slf4j
@Service
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${spring.mail.host:}")
    private String smtpHost;

    @Value("${app.mail.from:ApexGym <no-reply@apexgym.local>}")
    private String fromAddress;

    @Value("${app.mail.log-links:false}")
    private boolean logLinks;

    @Value("${gym.branding.name:ApexGym}")
    private String gymName = "ApexGym";

    @Value("${gym.payment.currency:KES}")
    private String currency = "KES";

    /** Dev-only cache so local tooling can retrieve the most recent token. Empty in prod. */
    private final ConcurrentHashMap<String, String> devTokenCache = new ConcurrentHashMap<>();

    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.mailSenderProvider = mailSenderProvider;
    }

    public void sendEmailVerification(String toEmail, String token) {
        String link = frontendUrl + "/verify-email?token=" + token;
        rememberDevToken("VERIFY_" + toEmail, token);
        deliver(toEmail, "Verify your " + gymName + " account",
                "Welcome to " + gymName + "!\n\n" +
                "Please confirm your email address by opening the link below (valid for 24 hours):\n\n" +
                link + "\n\n" +
                "If you did not create an account, you can ignore this message.",
                link);
    }

    public void sendPasswordResetEmail(String toEmail, String token) {
        String link = frontendUrl + "/reset-password?token=" + token;
        rememberDevToken("RESET_" + toEmail, token);
        deliver(toEmail, "Reset your " + gymName + " password",
                "We received a request to reset your " + gymName + " password.\n\n" +
                "Open the link below to choose a new password (valid for 60 minutes):\n\n" +
                link + "\n\n" +
                "If you did not request this, no action is needed and your password stays the same.",
                link);
    }

    public void sendStaffInvitation(String toEmail, String roleName, String token) {
        String link = frontendUrl + "/accept-invite?token=" + token;
        rememberDevToken("INVITE_" + toEmail, token);
        String role = roleName != null ? roleName.replace("ROLE_", "").replace('_', ' ').toLowerCase() : "staff";
        deliver(toEmail, "You're invited to join the " + gymName + " team",
                "You have been invited to join " + gymName + " as " + role + ".\n\n" +
                "Accept the invitation and set your password here (valid for 48 hours):\n\n" +
                link + "\n\n" +
                "If you were not expecting this invitation, please ignore this email.",
                link);
    }

    public void sendRenewalReminder(String toEmail, String memberName, String planName, LocalDate endDate, java.math.BigDecimal price) {
        boolean lastDay = endDate != null && !endDate.isAfter(LocalDate.now());
        deliver(toEmail, lastDay ? "Your " + gymName + " membership ends today" : "Your " + gymName + " membership ends soon",
                "Hi " + (memberName != null ? memberName : "there") + ",\n\n" +
                "Your " + planName + " membership " + (lastDay ? "ends today" : "ends on " + endDate) + ".\n\n" +
                "Renew in seconds with M-Pesa from the member portal (you'll get a payment prompt on your phone)," +
                " or pay cash at the front desk:\n\n" +
                frontendUrl + "/member\n\n" +
                (price != null ? "Renewal price: " + currency + " " + price.stripTrailingZeros().toPlainString() + "\n\n" : "") +
                "See you at the gym,\nThe " + gymName + " Team",
                null);
    }

    public void sendWaitlistPromotedEmail(String toEmail, String memberName, String className, String startTimeFormatted, String room) {
        deliver(toEmail, "Spot Confirmed: " + className + " at " + gymName,
                "Hi " + (memberName != null ? memberName : "there") + ",\n\n" +
                "Good news! A spot opened up and your booking for " + className + " (" + startTimeFormatted + ", " + room + ") is now CONFIRMED.\n\n" +
                "View your bookings: " + frontendUrl + "/classes\n\n" +
                "See you in class,\nThe " + gymName + " Team",
                null);
    }

    public void sendClassCancelledEmail(String toEmail, String memberName, String className, String startTimeFormatted) {
        deliver(toEmail, "Class Cancelled: " + className + " at " + gymName,
                "Hi " + (memberName != null ? memberName : "there") + ",\n\n" +
                "We're sorry — the " + className + " session scheduled for " + startTimeFormatted + " has been cancelled.\n\n" +
                "Browse upcoming classes: " + frontendUrl + "/classes\n\n" +
                "The " + gymName + " Team",
                null);
    }

    public String getDevToken(String key) {
        return devTokenCache.get(key);
    }

    private void rememberDevToken(String key, String token) {
        if (logLinks) {
            devTokenCache.put(key, token);
        }
    }

    private void deliver(String to, String subject, String body, String secretLink) {
        JavaMailSender sender = smtpHost.isBlank() ? null : mailSenderProvider.getIfAvailable();

        if (sender == null) {
            if (logLinks) {
                log.info("[EMAIL][DEV] To: {} | Subject: {}{}", to, subject, secretLink != null ? " | Link: " + secretLink : "");
            } else {
                log.warn("[EMAIL] SMTP not configured; message '{}' to {} was not delivered", subject, maskEmail(to));
            }
            return;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            sender.send(message);
            log.info("[EMAIL] Sent '{}' to {}", subject, maskEmail(to));
        } catch (MailException e) {
            // Never fail the business operation because the mail relay is down
            log.error("[EMAIL] Failed to send '{}' to {}: {}", subject, maskEmail(to), e.getMessage());
        }
    }

    static String maskEmail(String email) {
        if (email == null) return "unknown";
        int at = email.indexOf('@');
        if (at <= 1) return "***" + (at >= 0 ? email.substring(at) : "");
        return email.charAt(0) + "***" + email.substring(at);
    }
}
