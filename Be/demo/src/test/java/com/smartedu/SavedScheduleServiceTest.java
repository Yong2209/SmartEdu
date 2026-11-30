package com.smartedu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.schedule_management.dto.SavedScheduleDtos;
import com.smartedu.modules.schedule_management.entity.SavedSchedule;
import com.smartedu.modules.schedule_management.repository.SavedScheduleRepository;
import com.smartedu.modules.schedule_management.repository.ScheduleOptionRepository;
import com.smartedu.modules.schedule_management.service.SavedScheduleService;
import com.smartedu.modules.schedule_management.service.WeeklyScheduleService;
import com.smartedu.modules.user_management.entity.User;

@ExtendWith(MockitoExtension.class)
class SavedScheduleServiceTest {

    @Mock private SavedScheduleRepository savedRepository;
    @Mock private ScheduleOptionRepository optionRepository;
    @Mock private CurrentUserResolver currentUserResolver;
    @Mock private WeeklyScheduleService weeklyScheduleService;

    private SavedScheduleService service;
    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(42L);
        when(currentUserResolver.requireCurrentUser()).thenReturn(user);
        service = new SavedScheduleService(
                savedRepository,
                optionRepository,
                currentUserResolver,
                weeklyScheduleService,
                new ObjectMapper()
        );
    }

    @Test
    void savesManualScheduleSnapshotAndReturnsLibraryMetadata() throws Exception {
        var snapshot = new ObjectMapper().readTree("""
                {
                  "version": 1,
                  "semesterName": "Học kỳ 2 · 2026-2027",
                  "option": {
                    "optionId": -123,
                    "optionName": "Phương án #1",
                    "totalCredits": 15,
                    "sections": [{"courseCode": "CS101"}, {"courseCode": "CS102"}]
                  },
                  "weeklySchedule": {"meetings": []}
                }
                """);
        when(savedRepository.save(any(SavedSchedule.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.save(new SavedScheduleDtos.SaveRequest(
                null,
                "  Lịch ưu tiên  ",
                snapshot
        ));

        ArgumentCaptor<SavedSchedule> savedCaptor = ArgumentCaptor.forClass(SavedSchedule.class);
        verify(savedRepository).save(savedCaptor.capture());
        SavedSchedule persisted = savedCaptor.getValue();
        assertEquals(user, persisted.getUser());
        assertNull(persisted.getScheduleOption());
        assertTrue(persisted.getSnapshotJson().contains("CS101"));
        assertEquals("Lịch ưu tiên", persisted.getDisplayName());
        assertTrue(response.manual());
        assertEquals("Học kỳ 2 · 2026-2027", response.semesterName());
        assertEquals(2, response.courseCount());
        assertEquals("15", response.totalCredits().toPlainString());
    }

    @Test
    void rejectsSavedSchedulesThatDoNotBelongToCurrentUser() {
        when(savedRepository.findByIdAndUserId(99L, user.getId()))
                .thenReturn(Optional.empty());

        BusinessException error = assertThrows(
                BusinessException.class,
                () -> service.delete(99L)
        );

        assertEquals(HttpStatus.NOT_FOUND, error.getStatus());
        assertFalse(error.getMessage().isBlank());
        verify(savedRepository).findByIdAndUserId(99L, 42L);
    }
}
