package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import java.nio.file.Files;
import java.nio.file.Path;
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
        String path = "outputs/smartedu-schedule-sample/bang-diem-mau.xlsx";
        assertThat(html).contains("href=\"" + path + "\"");
        byte[] excel = Files.readAllBytes(Path.of("../../Fe", path));
        String email = UUID.randomUUID() + "@example.test";
        var user = registration.registerByAdmin("Sample", email, email, null, "SampleTest123!", "STUDENT");
        var result = records.importTranscript(user, null, new MockMultipartFile("file", "bang-diem-mau.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", excel));
        assertThat(result.getErrors()).isEmpty();
        assertThat(records.listPassedRecords(user)).hasSize(2);
    }
}
