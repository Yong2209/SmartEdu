package com.smartedu.modules.ai_integration.service;

import com.smartedu.modules.ai_integration.entity.Question;
import com.smartedu.modules.learning.repository.MaterialContentRepository;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.RequestScope;

@Component
@RequestScope
@RequiredArgsConstructor
public class QuizCitations {
    private final MaterialContentRepository repository;
    private final Map<Long, SourcePages> pages = new HashMap<>();

    public Long page(Question question) {
        if (question.getSourceMaterial() == null || question.getReferenceExcerpt() == null) return null;
        Long id = question.getSourceMaterial().getId();
        return pages.computeIfAbsent(id, key -> SourcePages.load(repository, key))
                .locate(question.getReferenceExcerpt());
    }
}
