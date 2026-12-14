package com.smartedu.modules.ai_integration.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartedu.modules.ai_integration.dto.AiDtos.GenerateQuestionsRequest;
import com.smartedu.modules.learning.service.DocumentExtractionService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class AiPageAndBatchTest {
    @Test void pdfIncludesEmptyPagesAndPreservesOriginalNumbers() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (PDDocument pdf = new PDDocument()) {
            for (String line : List.of("Alpha", "", "Third page quotation", "")) {
                PDPage page = new PDPage();
                pdf.addPage(page);
                if (line.isEmpty()) continue;
                try (var stream = new PDPageContentStream(pdf, page)) {
                    stream.beginText();
                    stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    stream.newLineAtOffset(30, 600);
                    stream.showText(line);
                    stream.endText();
                }
            }
            pdf.save(bytes);
        }
        String text = new DocumentExtractionService().extract(new ByteArrayInputStream(bytes.toByteArray()), "pdf");
        assertThat(text.split("\f", -1)).hasSize(5);
        var pages = new SourcePages(SourcePages.range(text, 3, 4));
        assertThat(pages.locate("Third\npage quotation")).isEqualTo(3L);
        assertThat(pages.locate("Alpha")).isNull();
    }

    @Test void unknownOrAmbiguousPagesAreNeverGuessed() {
        assertThat(new SourcePages("No page boundaries").locate("No page")).isNull();
        var pages = new SourcePages("\fCommon heading\none\fCommon heading\ntwo");
        assertThat(pages.locate("Common heading")).isNull();
        assertThat(pages.locate("not present")).isNull();
        assertThat(pages.locate("two")).isEqualTo(2L);
    }

    @Test void generates250DistinctQuestionsAndIgnoresWrongModelPage() throws Exception {
        var mapper = new ObjectMapper();
        var service = new AiQuestionService(null,null,null,null,null,null,mapper,null) {
            int calls;
            @Override protected String invokeGeminiHttp(String prompt) throws Exception {
                List<Object> qs = new ArrayList<>();
                for (int i = 0; i < 10; i++) {
                    qs.add(Map.of("content","Question number " + (calls * 10 + i),
                            "referencePage",1, "referenceExcerpt","Source text",
                            "options",List.of(Map.of("content","True","isCorrect",true),
                                              Map.of("content","False","isCorrect",false))));
                }
                calls++;
                return mapper.writeValueAsString(Map.of("candidates",List.of(Map.of("content",
                        Map.of("parts", List.of(Map.of("text",mapper.writeValueAsString(qs))))))));
            }
        };
        var req = new GenerateQuestionsRequest();
        req.setQuestionType("TRUE_FALSE");
        req.setQuestionCount(250);
        var result = service.generateBatches("\fIntroduction\fSource text", req);
        assertThat(service.calls).isEqualTo(25);
        assertThat(result).hasSize(250).allSatisfy(q -> assertThat(q.referencePage()).isEqualTo(2L));
        req.setQuestionCount(251);
        assertThatThrownBy(() -> service.generateQuestions(null,req)).hasMessageContaining("250");
    }
    static class Responses extends AiQuestionService {
        int calls;
        final List<String> replies;
        Responses(String... replies) {
            super(null,null,null,null,null,null,new ObjectMapper(),null);
            this.replies = List.of(replies);
        }
        @Override protected String invokeGeminiHttp(String prompt) throws Exception {
            String text = replies.get(calls++);
            if (text.equals("timeout")) throw new java.net.http.HttpTimeoutException("timeout");
            if (text.equals("blocked")) return "{\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}";
            return new ObjectMapper().writeValueAsString(Map.of("candidates", List.of(Map.of(
                    "content", Map.of("parts", List.of(Map.of("text", text)))))));
        }
    }

    private GenerateQuestionsRequest oneQuestion() {
        var req = new GenerateQuestionsRequest();
        req.setQuestionType("TRUE_FALSE");
        req.setQuestionCount(1);
        req.setDifficulty("EASY");
        return req;
    }

    @Test void malformedAndEmptyResponsesRecoverOnThirdCall() throws Exception {
        var service = new Responses("[{\"content\" q}]", "[]", """
                [{"content":"Example","options":[{"content":"True","isCorrect":true},
                {"content":"False","isCorrect":false}]}]
                """);
        assertThat(service.generateBatches("source",oneQuestion())).hasSize(1);
        assertThat(service.calls).isEqualTo(3);
    }

    @Test void invalidResponsesStopAfterThreeWithSafeGuidance() {
        var service = new Responses("bad","[{}]","[{\"secret\" q}]");
        assertThatThrownBy(() -> service.generateBatches("source",oneQuestion()))
                .hasMessageContaining("3 lần").hasMessageContaining("giảm số câu")
                .hasMessageNotContaining("secret").hasMessageNotContaining("Unexpected");
        assertThat(service.calls).isEqualTo(3);
    }

    @Test void timeoutAndMalformedResponseShareTheSameRetryLimit() {
        var service = new Responses("timeout","bad","timeout");
        assertThatThrownBy(() -> service.generateBatches("source",oneQuestion()))
                .isInstanceOf(java.net.http.HttpTimeoutException.class);
        assertThat(service.calls).isEqualTo(3);
    }

    @Test void blockedRequestsAreNotRetried() {
        var service = new Responses("blocked");
        assertThatThrownBy(() -> service.generateBatches("source",oneQuestion()))
                .hasMessageContaining("học liệu khác");
        assertThat(service.calls).isOne();
    }
}
