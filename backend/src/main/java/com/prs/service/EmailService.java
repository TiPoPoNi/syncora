package com.prs.service;

import com.prs.entity.NotificationDeliveryStatus;
import jakarta.mail.internet.MimeMessage;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Dual-mode email notification & provisioning transport.
 * Uses Spring Boot JavaMailSender over configured SMTP when enabled, and falls back
 * safely to an in-memory auditable mock transport in development/testing environments.
 */
@Slf4j
@Service
public class EmailService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.enabled:false}")
    private boolean emailEnabled;

    @Value("${app.mail.host:localhost}")
    private String mailHost;

    @Value("${app.mail.from:no-reply@syncora.example}")
    private String fromAddress = "no-reply@syncora.example";

    private boolean simulateFailure = false;
    private final List<SentEmailRecord> sentHistory = Collections.synchronizedList(new ArrayList<>());

    public EmailService() {
        this.mailSender = null;
    }

    @Autowired
    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider) {
        this.mailSender = mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null;
    }

    EmailService(JavaMailSender mailSender, boolean emailEnabled, String fromAddress) {
        this.mailSender = mailSender;
        this.emailEnabled = emailEnabled;
        if (fromAddress != null && !fromAddress.isBlank()) {
            this.fromAddress = fromAddress;
        }
    }

    public boolean isEmailDeliveryEnabled() {
        return emailEnabled && mailSender != null;
    }

    public void setSimulateFailure(boolean simulate) {
        this.simulateFailure = simulate;
    }

    public List<SentEmailRecord> getSentHistory() {
        return Collections.unmodifiableList(sentHistory);
    }

    public void clearHistory() {
        sentHistory.clear();
    }

    public NotificationDeliveryStatus sendTemplatedEmail(
            String toEmail,
            String subject,
            String heading,
            String bodyParagraph,
            String actionLabel,
            String actionUrl) {
        String safeBody = (bodyParagraph != null ? bodyParagraph : "")
                + (actionUrl != null && !actionUrl.isBlank() ? "\n\n" + actionLabel + ": " + actionUrl : "");
        return sendEmail(toEmail, subject, safeBody, buildHtmlTemplate(heading, bodyParagraph, actionLabel, actionUrl));
    }

    public NotificationDeliveryStatus sendEmail(String toEmail, String subject, String body) {
        return sendEmail(toEmail, subject, body, null);
    }

    public NotificationDeliveryStatus sendEmail(String toEmail, String subject, String body, String htmlBody) {
        if (toEmail == null || toEmail.isBlank() || !toEmail.contains("@")) {
            log.warn("Email delivery rejected: invalid recipient address '{}'", toEmail);
            return NotificationDeliveryStatus.FAILED;
        }

        if (simulateFailure) {
            log.warn("Email transport simulated delivery failure to '{}'", toEmail);
            return NotificationDeliveryStatus.FAILED;
        }

        if (emailEnabled && mailSender != null) {
            try {
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
                helper.setFrom(fromAddress != null && !fromAddress.isBlank() ? fromAddress : "no-reply@syncora.example");
                helper.setTo(toEmail.trim());
                helper.setSubject(subject != null ? subject : "SYNCORA Notification");
                String plain = body != null ? body : "";
                String html = htmlBody != null ? htmlBody : buildHtmlTemplate(subject, plain, null, null);
                helper.setText(plain, html);
                mailSender.send(message);

                log.info("[SMTP EMAIL SENT] Host: {} | To: {} | Subject: '{}'", mailHost, toEmail, subject);
                sentHistory.add(new SentEmailRecord(toEmail, subject, plain, LocalDateTime.now()));
                return NotificationDeliveryStatus.SENT;
            } catch (Exception ex) {
                log.error("SMTP email delivery failed to '{}': {}", toEmail, ex.getMessage());
                return NotificationDeliveryStatus.FAILED;
            }
        }

        log.info("[MOCK EMAIL TRANSPORT] To: {} | Subject: '{}' | Body length: {} chars",
                toEmail, subject, body != null ? body.length() : 0);
        sentHistory.add(new SentEmailRecord(toEmail, subject, body, LocalDateTime.now()));
        return NotificationDeliveryStatus.SENT;
    }

    public String buildHtmlTemplate(String heading, String bodyParagraph, String actionLabel, String actionUrl) {
        String safeHeading = HtmlUtils.htmlEscape(heading != null ? heading : "SYNCORA Notification");
        String safeBody = HtmlUtils.htmlEscape(bodyParagraph != null ? bodyParagraph : "").replace("\n", "<br/>");
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><body style=\"font-family:Arial,sans-serif;background:#f8fafc;padding:24px;color:#0f172a;\">")
                .append("<div style=\"max-width:560px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:10px;padding:24px;\">")
                .append("<div style=\"font-size:12px;font-weight:700;color:#2563eb;letter-spacing:0.06em;\">SYNCORA · PLAN. COORDINATE. DELIVER.</div>")
                .append("<h2 style=\"margin:12px 0;font-size:18px;color:#0f172a;\">").append(safeHeading).append("</h2>")
                .append("<p style=\"font-size:14px;line-height:1.6;color:#334155;\">").append(safeBody).append("</p>");
        if (actionUrl != null && !actionUrl.isBlank()) {
            String safeUrl = HtmlUtils.htmlEscape(actionUrl);
            String safeLabel = HtmlUtils.htmlEscape(actionLabel != null ? actionLabel : "Open SYNCORA");
            html.append("<p style=\"margin:20px 0;\"><a href=\"").append(safeUrl)
                    .append("\" style=\"display:inline-block;padding:10px 18px;background:#2563eb;color:#ffffff;text-decoration:none;border-radius:6px;font-weight:600;\">")
                    .append(safeLabel).append("</a></p>");
        }
        html.append("<hr style=\"border:none;border-top:1px solid #e2e8f0;margin:20px 0;\"/>")
                .append("<p style=\"font-size:12px;color:#64748b;\">Automated notification from SYNCORA Project Scheduling &amp; Resource Management.</p>")
                .append("</div></body></html>");
        return html.toString();
    }

    @Data
    @AllArgsConstructor
    public static class SentEmailRecord {
        private String toEmail;
        private String subject;
        private String body;
        private LocalDateTime sentAt;
    }
}
