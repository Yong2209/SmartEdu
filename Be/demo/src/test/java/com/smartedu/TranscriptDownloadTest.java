package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.file.Files;
import java.nio.file.Path;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import com.smartedu.modules.course_registration.service.StudentAcademicRecordService;
import com.smartedu.modules.authentication.service.RegistrationService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@Transactional
class TranscriptDownloadTest {
    @TempDir static Path directory;
    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("smartedu.storage.upload-dir", () -> directory.toString());
    }
    @Autowired StudentAcademicRecordService records;
    @Autowired RegistrationService registration;

    @Test
    void importDownloadedSample() throws Exception {
        String html = Files.readString(Path.of("../../Fe/user_edit.html"));
        String encoded = html.split("data:text/csv;charset=utf-8,", 2)[1].split("\"", 2)[0];
        byte[] csv = URLDecoder.decode(encoded, StandardCharsets.UTF_8).getBytes(StandardCharsets.UTF_8);
        String email = UUID.randomUUID() + "@example.test";
        var user = registration.registerByAdmin("Sample", email, email, null, "SampleTest123!", "STUDENT");
        var result = records.importTranscript(user, null, new MockMultipartFile("file","bang-diem-mau.csv","text/csv",csv));
        assertThat(result.getErrors()).isEmpty();
        assertThat(records.listPassedRecords(user)).hasSize(2);
    }
}
