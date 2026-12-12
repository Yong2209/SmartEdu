package com.smartedu.modules.authentication.client;

import java.nio.charset.StandardCharsets;
import java.net.http.HttpClient;
import java.util.Map;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.MailSendException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

@Component
public class EmailVerificationClient {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(EmailVerificationClient.class);
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    @Value("${SMARTEDU_SCRIPT_URL:}")
    private String scriptUrl = "";

    @Value("${SMARTEDU_SCRIPT_SECRET:}")
    private String scriptSecret = "";

    private final RestClient script = createScriptClient();

    private static RestClient createScriptClient() {
        // ContentService redirects POST to a one-time GET on script.googleusercontent.com.
        var http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(java.time.Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(25000);
        return RestClient.builder().requestFactory(factory).build();
    }

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final int otpExpirationMinutes;
    private final int passwordResetExpirationMinutes;

    public EmailVerificationClient(
            JavaMailSender mailSender,
            @Value("${smartedu.mail.from:}") String fromAddress,
            @Value("${smartedu.auth.email-otp-expiration-minutes:15}") int otpExpirationMinutes,
            @Value("${smartedu.auth.password-reset-expiration-minutes:30}") int passwordResetExpirationMinutes) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress == null ? "" : fromAddress.trim();
        this.otpExpirationMinutes = otpExpirationMinutes;
        this.passwordResetExpirationMinutes = passwordResetExpirationMinutes;
    }

    public void sendOtp(String recipient, String otp) {
        sendCode(
                recipient,
                otp,
                "verify", "Mã xác thực email SmartEdu",
                "Xác thực địa chỉ email",
                otpExpirationMinutes,
                "Nhập mã này vào cửa sổ xác thực đang mở trong SmartEdu để kích hoạt tài khoản."
        );
    }

    public void sendPasswordResetOtp(String recipient, String otp) {
        sendCode(
                recipient,
                otp,
                "reset", "Mã OTP khôi phục mật khẩu SmartEdu",
                "Khôi phục mật khẩu",
                passwordResetExpirationMinutes,
                "Nhập mã này cùng mật khẩu mới trong cửa sổ khôi phục SmartEdu. Nếu bạn không yêu cầu, hãy bỏ qua email này."
        );
    }

    private void sendCode(
            String recipient,
            String otp,
            String action, String subject,
            String heading,
            int expirationMinutes,
            String instruction
    ) {
        if (!scriptUrl.isBlank() || !scriptSecret.isBlank()) {
            if (!scriptUrl.matches("https://script[.]google[.]com/macros/s/[A-Za-z0-9_-]+/exec")
                    || scriptSecret.isBlank() || scriptSecret.length() < 32) {
                throw new MailPreparationException("Incomplete Apps Script configuration.");
            }
            try {
                byte[] payload = JSON.writeValueAsBytes(Map.of("secret", scriptSecret, "to", recipient,
                        "code", otp, "action", action, "minutes", expirationMinutes));
                String result = script.post().uri(scriptUrl)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .contentLength(payload.length)
                        .body(payload)
                        .retrieve().body(String.class);
                if (!"SMARTEDU_OK".equals(result)) {
                    LOG.warn("OTP delivery: {}", "REJECTED".equals(result) ? "rejected" : "unexpected reply");
                    throw new MailSendException("OTP delivery was not confirmed.");
                }
            } catch (RestClientException | com.fasterxml.jackson.core.JsonProcessingException ex) {
                LOG.warn("OTP transport failure: {}", ex instanceof org.springframework.web.client.RestClientResponseException response
                        ? response.getStatusCode().value() : ex.getClass().getSimpleName());
                throw new MailSendException("Could not send OTP through Apps Script.");
            }
            return;
        }
        if (fromAddress.isBlank()) {
            throw new MailPreparationException("SMARTEDU_MAIL_FROM is not configured.");
        }
        String html = buildHtml(heading, otp, expirationMinutes, instruction);

        MimeMessage message = mailSender.createMimeMessage();
        try {
            MimeMessageHelper helper = new MimeMessageHelper(
                    message,
                    false,
                    StandardCharsets.UTF_8.name()
            );
            helper.setFrom(fromAddress, "SmartEdu");
            helper.setTo(recipient);
            helper.setSubject(subject);
            helper.setText(html, true);
        } catch (MessagingException | java.io.UnsupportedEncodingException exception) {
            throw new MailPreparationException("Could not prepare the SmartEdu OTP email.", exception);
        }
        mailSender.send(message);
    }

    private String buildHtml(
            String heading,
            String otp,
            int expirationMinutes,
            String instruction
    ) {
        return """
                <!doctype html>
                <html lang="vi">
                  <body style="margin:0;background:#f7f7fc;font-family:Arial,sans-serif;color:#20283b">
                    <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="padding:32px 12px;background:#f7f7fc">
                      <tr><td align="center">
                        <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:560px;background:#ffffff;border:1px solid #e6e7f1;border-radius:16px">
                          <tr><td style="padding:28px 32px 12px">
                            <div style="font-size:12px;font-weight:bold;letter-spacing:2px;color:#5548d7">SMARTEDU</div>
                            <h1 style="margin:18px 0 8px;font-size:22px;color:#182137">%s</h1>
                            <p style="margin:0;color:#68738b;font-size:14px;line-height:1.6">Dùng mã bên dưới để tiếp tục thao tác trên tài khoản của bạn.</p>
                          </td></tr>
                          <tr><td align="center" style="padding:16px 32px 20px">
                            <div style="display:inline-block;padding:16px 28px;border-radius:12px;background:#f1efff;color:#4437c0;font-size:32px;font-weight:bold;letter-spacing:8px">%s</div>
                            <p style="margin:14px 0 0;color:#68738b;font-size:13px">Mã có hiệu lực trong <strong>%d phút</strong> và chỉ sử dụng một lần.</p>
                          </td></tr>
                          <tr><td style="padding:0 32px 28px">
                            <p style="margin:0;color:#68738b;font-size:13px;line-height:1.7">%s</p>
                            <p style="margin:18px 0 0;color:#9aa2b6;font-size:11px;line-height:1.6">Vì lý do bảo mật, không chia sẻ mã này với bất kỳ ai. Email được gửi tự động từ SmartEdu.</p>
                          </td></tr>
                        </table>
                      </td></tr>
                    </table>
                  </body>
                </html>
                """.formatted(heading, otp, expirationMinutes, instruction);
    }
}
