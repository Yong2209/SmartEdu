package com.smartedu.modules.academic_management.service;

import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.modules.academic_management.entity.Course;

final class CourseNames {
    private final Map<String, String> owners = new HashMap<>();

    CourseNames(List<Course> courses) {
        courses.forEach(c -> owners.put(key(c.getCourseName()), c.getCourseCode()));
    }

    private static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    void check(String name, String currentCode) {
        String owner = owners.get(key(name));
        if (owner != null && !owner.equalsIgnoreCase(currentCode)) {
            throw new BusinessException("Tên học phần đã thuộc mã " + owner + ".", HttpStatus.CONFLICT);
        }
    }

    void saved(String code, String previousName, String name) {
        if (previousName != null) owners.remove(key(previousName));
        owners.put(key(name), code);
    }
}
