package com.smartedu.modules.ai_integration.service;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class SourcePages {
    private static final Pattern SPACE = Pattern.compile("(?U)\\s+");
    private final String[] pages;

    SourcePages(String source) {
        pages = source != null && source.startsWith("\f") ? source.split("\f", -1) : new String[0];
        for (int i = 1; i < pages.length; i++) pages[i] = normalize(pages[i]);
    }

    private static String normalize(String text) {
        return SPACE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replace("\u00ad", "").toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    static SourcePages load(com.smartedu.modules.learning.repository.MaterialContentRepository repository, Long id) {
        return new SourcePages(id == null ? null : repository.findByLearningMaterialId(id)
                .map(com.smartedu.modules.learning.entity.MaterialContent::getExtractedText).orElse(null));
    }

    Long locate(String excerpt) {
        if (excerpt == null || pages.length == 0) return null;
        String quote = normalize(excerpt);
        if (quote.isBlank()) return null;
        Long match = null;
        for (int i = 1; i < pages.length; i++) {
            if (pages[i].contains(quote)) {
                if (match != null) return null;
                match = (long) i;
            }
        }
        return match;
    }

    static String range(String text, int first, int last) {
        String[] pages = text.split("\f", -1);
        return "\f".repeat(first) + String.join("\f", java.util.Arrays.copyOfRange(pages, first, last + 1));
    }

    static String promptText(String text) {
        if (!text.startsWith("\f")) return text;
        String[] pages = text.split("\f", -1);
        StringBuilder result = new StringBuilder();
        for (int i = 1; i < pages.length; i++) {
            if (!pages[i].isBlank()) result.append("\n[Trang PDF ").append(i).append("]\n").append(pages[i]);
        }
        return result.toString();
    }
}
