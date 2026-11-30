package com.smartedu;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.smartedu.modules.schedule_management.repository.SavedScheduleRepository;

@SpringBootTest
class SmartEduApplicationTests {

    @Autowired
    private SavedScheduleRepository savedScheduleRepository;

    @Test
    void contextLoads() {
    }

    @Test
    void savedScheduleLibraryQueryWorksAgainstConfiguredDatabase() {
        savedScheduleRepository.findByUserIdOrderBySavedAtDesc(Long.MAX_VALUE);
    }
}
