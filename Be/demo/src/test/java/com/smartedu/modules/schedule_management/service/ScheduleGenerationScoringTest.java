package com.smartedu.modules.schedule_management.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.smartedu.modules.academic_management.entity.CourseSection;
import com.smartedu.modules.academic_management.entity.SectionMeeting;
import com.smartedu.modules.course_registration.entity.RegistrationPreference;

class ScheduleGenerationScoringTest {

    private final ScheduleGenerationService scoringService = new ScheduleGenerationService(
            null, null, null, null, null, null, null, null);

    @Test
    void preferredShiftRewardsMatchingMeetingsAndPenalizesOtherShifts() {
        RegistrationPreference preference = RegistrationPreference.builder()
                .preferredShift("MORNING")
                .avoidSaturday(false)
                .compactDays(false)
                .minimizeGaps(false)
                .build();

        var morningScore = score(preference, meeting(2, 2, 3));
        var afternoonScore = score(preference, meeting(2, 8, 9));

        assertThat(morningScore).isEqualByComparingTo("112.0000");
        assertThat(afternoonScore).isEqualByComparingTo("92.0000");
        assertThat(morningScore).isGreaterThan(afternoonScore);
    }

    @Test
    void avoidSaturdayUsesSmartEduWeekdaySevenConvention() {
        RegistrationPreference preference = RegistrationPreference.builder()
                .preferredShift("ANY")
                .avoidSaturday(true)
                .compactDays(false)
                .minimizeGaps(false)
                .build();

        assertThat(score(preference, meeting(7, 2, 3))).isEqualByComparingTo("85.0000");
        assertThat(score(preference, meeting(6, 2, 3))).isEqualByComparingTo("100.0000");
    }

    @Test
    void gapCriteriaAndConfiguredDailyGapLimitAffectRanking() {
        RegistrationPreference preference = RegistrationPreference.builder()
                .preferredShift("ANY")
                .avoidSaturday(false)
                .compactDays(false)
                .minimizeGaps(true)
                .maxGapPeriods(1)
                .build();

        assertThat(score(preference, meeting(2, 1, 2), meeting(2, 5, 6)))
                .isEqualByComparingTo("84.0000");
    }

    private java.math.BigDecimal score(RegistrationPreference preference, SectionMeeting... meetings) {
        CourseSection section = CourseSection.builder()
                .meetings(new ArrayList<>(Arrays.asList(meetings)))
                .build();
        return scoringService.calculateScore(List.of(section), preference);
    }

    private SectionMeeting meeting(int weekday, int startPeriod, int endPeriod) {
        return SectionMeeting.builder()
                .weekday(weekday)
                .startPeriod(startPeriod)
                .endPeriod(endPeriod)
                .build();
    }
}
