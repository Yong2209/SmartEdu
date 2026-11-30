package com.smartedu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.schedule_management.dto.SavedScheduleDtos;
import com.smartedu.modules.schedule_management.repository.SavedScheduleRepository;
import com.smartedu.modules.schedule_management.repository.ScheduleOptionRepository;
import com.smartedu.modules.schedule_management.service.SavedScheduleService;
import com.smartedu.modules.schedule_management.service.WeeklyScheduleService;
import com.smartedu.modules.user_management.entity.User;
import com.smartedu.modules.user_management.repository.UserRepository;

@SpringBootTest
class SavedScheduleDatabaseIntegrationTest {

    @Autowired private SavedScheduleRepository savedScheduleRepository;
    @Autowired private ScheduleOptionRepository scheduleOptionRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private WeeklyScheduleService weeklyScheduleService;
    @Autowired private ObjectMapper objectMapper;

    @Test
    @Transactional
    void manualScheduleLifecyclePersistsAndCanBeManagedInSqlServer() throws Exception {
        User user = userRepository.findAll().stream().findFirst().orElse(null);
        Assumptions.assumeTrue(user != null, "The configured database needs one account for this integration check.");

        CurrentUserResolver userResolver = mock(CurrentUserResolver.class);
        when(userResolver.requireCurrentUser()).thenReturn(user);
        SavedScheduleService service = new SavedScheduleService(
                savedScheduleRepository,
                scheduleOptionRepository,
                userResolver,
                weeklyScheduleService,
                objectMapper
        );
        var snapshot = objectMapper.readTree("""
                {
                  "version": 1,
                  "semesterName": "Kiểm thử tích hợp",
                  "option": {
                    "optionName": "Lịch kiểm thử",
                    "totalCredits": 3,
                    "sections": [{"courseCode": "TEST101"}]
                  },
                  "weeklySchedule": {
                    "meetings": [{
                      "courseCode": "TEST101",
                      "courseName": "Học phần kiểm thử",
                      "weekday": 2,
                      "startPeriod": 1,
                      "endPeriod": 2
                    }]
                  }
                }
                """);

        var created = service.save(new SavedScheduleDtos.SaveRequest(
                null,
                "Lịch tích hợp",
                snapshot
        ));

        assertEquals(1, service.getMySchedules().stream()
                .filter(item -> item.id().equals(created.id()))
                .findFirst().orElseThrow().courseCount());
        var details = service.getDetails(created.id());
        assertTrue(details.manual());
        assertEquals(1, details.snapshot().path("weeklySchedule").path("meetings").size());

        var renamed = service.rename(created.id(), new SavedScheduleDtos.RenameRequest("Lịch đã đổi tên"));
        assertEquals("Lịch đã đổi tên", renamed.displayName());
        service.delete(created.id());
        assertFalse(savedScheduleRepository.findByIdAndUserId(created.id(), user.getId()).isPresent());
    }
}
