package com.smartedu.modules.learning.service;

import java.io.InputStream;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.springframework.stereotype.Service;

@Service
public class DocumentExtractionService {

    public String extract(
        InputStream input,
        String extension
    ) throws Exception {

        if ("pdf".equalsIgnoreCase(extension)) {

            try (PDDocument document =
                     Loader.loadPDF(input.readAllBytes())) {

                // One separator before every physical page, including empty pages.
                class PagedText extends PDFTextStripper {
                    int lastPage;
                    @Override
                    protected void startPage(org.apache.pdfbox.pdmodel.PDPage page) throws java.io.IOException {
                        int number = getCurrentPageNo();
                        getOutput().write("\f".repeat(number - lastPage));
                        lastPage = number;
                        super.startPage(page);
                    }

                    @Override
                    protected void writeString(String text) throws java.io.IOException {
                        super.writeString(text.replace('\f', ' '));
                    }
                }
                PagedText stripper = new PagedText();
                String text = stripper.getText(document);
                return text + "\f".repeat(document.getNumberOfPages() - stripper.lastPage);
            }
        }

        if ("docx".equalsIgnoreCase(extension)) {

            try (XWPFDocument document =
                     new XWPFDocument(input);
                 XWPFWordExtractor extractor =
                     new XWPFWordExtractor(document)) {

                return extractor.getText().replace('\f', ' ');
            }
        }

        throw new IllegalArgumentException(
            "Chỉ hỗ trợ PDF và DOCX"
        );
    }
}
