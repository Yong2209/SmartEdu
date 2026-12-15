package com.smartedu.modules.academic_management.service;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.text.Normalizer;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.academic_management.entity.Course;

class CourseNamesTest {
    @Test
    void checksCatalogAndEarlierImportRowsWhileAllowingOwnName() {
        String title = "Cơ sở dữ liệu";
        CourseNames names = new CourseNames(List.of(Course.builder()
                .courseCode("DEMO-CS201").courseName(title).build()));
        names.check(title, "demo-cs201");
        String variant = Normalizer.normalize(" CƠ   SỞ DỮ LIỆU ", Normalizer.Form.NFD);
        assertThrows(BusinessException.class, () -> names.check(variant, "CS102"));
        names.saved("DEMO-CS201", title, "SQL");
        names.check(title, "CS102");
        assertThrows(BusinessException.class, () -> names.check("sql", "CS102"));
    }
}
