package com.gym.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class EmailService {

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    // In-memory cache of most recently generated tokens for testing/dev inspection
    private final ConcurrentHashMap<String, String> devTokenCache = new ConcurrentHashMap<>();

    public void sendEmailVerification(String toEmail, String token) {
        devTokenCache.put("VERIFY_" + toEmail, token);
        String verifyUrl = frontendUrl + "/verify-email?token=" + token;

        log.info("\n" +
                "===============================================================\n" +
                "                 [EMAIL DISPATCH] EMAIL VERIFICATION           \n" +
                " To: {}\n" +
                " Subject: Verify your ApexGym account\n" +
                " Link: {}\n" +
                " Token: {}\n" +
                "===============================================================",
                toEmail, verifyUrl, token);
    }

    public void sendPasswordResetEmail(String toEmail, String token) {
        devTokenCache.put("RESET_" + toEmail, token);
        String resetUrl = frontendUrl + "/reset-password?token=" + token;

        log.info("\n" +
                "===============================================================\n" +
                "                 [EMAIL DISPATCH] PASSWORD RESET               \n" +
                " To: {}\n" +
                " Subject: Reset your ApexGym password\n" +
                " Link: {}\n" +
                " Token: {}\n" +
                " (Expires in 60 minutes)\n" +
                "===============================================================",
                toEmail, resetUrl, token);
    }

    public void sendStaffInvitation(String toEmail, String roleName, String token) {
        devTokenCache.put("INVITE_" + toEmail, token);
        String inviteUrl = frontendUrl + "/accept-invite?token=" + token;

        log.info("\n" +
                "===============================================================\n" +
                "                 [EMAIL DISPATCH] STAFF INVITATION             \n" +
                " To: {}\n" +
                " Role: {}\n" +
                " Subject: Invitation to join the ApexGym Staff Team\n" +
                " Link: {}\n" +
                " Token: {}\n" +
                " (Expires in 48 hours)\n" +
                "===============================================================",
                toEmail, roleName, inviteUrl, token);
    }

    public String getDevToken(String key) {
        return devTokenCache.get(key);
    }
}

