package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Properties;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;

import com.smartedu.modules.authentication.client.EmailVerificationClient;

class EmailVerificationClientTest {

    private JavaMailSender mailSender;
    private EmailVerificationClient emailClient;

    @BeforeEach
    void setUp() {
        mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage())
                .thenAnswer(ignored -> new MimeMessage(Session.getInstance(new Properties())));
        emailClient = new EmailVerificationClient(mailSender, "no-reply@smartedu.example", 15, 30);
    }

    @Test
    void sendsProfessionalVerificationEmailWithSixDigitCodeAndExpiry() throws Exception {
        emailClient.sendOtp("student@example.com", "004271");

        var message = capturedMessage();
        assertThat(message.getAllRecipients()[0].toString()).isEqualTo("student@example.com");
        assertThat(message.getSubject()).contains("SmartEdu");
        assertThat((String) message.getContent())
                .contains("SMARTEDU", "Xác thực địa chỉ email", "004271", "15 phút", "chỉ sử dụng một lần");
    }

    @Test
    void sendsPasswordResetOtpWithoutLoggingOrReturningTheCode() throws Exception {
        emailClient.sendPasswordResetOtp("student@example.com", "830194");

        var message = capturedMessage();
        assertThat(message.getSubject()).contains("khôi phục mật khẩu");
        assertThat((String) message.getContent())
                .contains("830194", "30 phút", "mật khẩu mới");
    }

    @Test
    void refusesToSendWhenFromAddressIsMissing() {
        var unconfiguredClient = new EmailVerificationClient(mailSender, "", 15, 30);

        assertThatThrownBy(() -> unconfiguredClient.sendOtp("student@example.com", "000001"))
                .isInstanceOf(MailPreparationException.class);
        verify(mailSender, never()).send(org.mockito.ArgumentMatchers.any(MimeMessage.class));
    }

    @Test
    void scriptDeliversBothOtpTypesAndDoesNotRetryOnSmtpAfterFailure() {
        var builder = org.springframework.web.client.RestClient.builder();
        var server = org.springframework.test.web.client.MockRestServiceServer.bindTo(builder).build();
        org.springframework.test.util.ReflectionTestUtils.setField(emailClient, "script", builder.build());
        org.springframework.test.util.ReflectionTestUtils.setField(emailClient, "scriptSecret", "a".repeat(32));
        String url = "https://script.google.com/macros/s/test/exec";
        org.springframework.test.util.ReflectionTestUtils.setField(emailClient, "scriptUrl", url);
        for (String code : java.util.List.of("004271", "830194")) {
            server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo(
                    url))
                    .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.action").value(code.equals("004271") ? "verify" : "reset"))
                    .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.code",
                            org.hamcrest.Matchers.containsString(code)))
                    .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess("SMARTEDU_OK", org.springframework.http.MediaType.TEXT_PLAIN));

        }
        server.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.anything())
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest()
                        .body("private details"));
        emailClient.sendOtp("student@example.com", "004271");
        emailClient.sendPasswordResetOtp("student@example.com", "830194");
        assertThatThrownBy(() -> emailClient.sendOtp("student@example.com", "012345"))
                .isInstanceOf(org.springframework.mail.MailSendException.class)
                .hasMessageNotContaining("private details");
        server.verify();
        verify(mailSender, never()).createMimeMessage();
    }

    private MimeMessage capturedMessage() {
        var captor = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        return captor.getValue();
    }
}
