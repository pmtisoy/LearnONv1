package com.it342g02.learnon.demo;

import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Self-contained one-page PDF with real object offsets; no network or temporary asset required. */
final class DemoLessonPdf implements MultipartFile {
    private final byte[] content = build();

    private static byte[] build() {
        String stream = "BT /F1 18 Tf 50 760 Td (Your accessible page checklist) Tj "
                + "/F1 12 Tf 0 -36 Td (1. Give the page a clear title and main heading.) Tj "
                + "0 -24 Td (2. Keep headings in a logical reading order.) Tj "
                + "0 -24 Td (3. Write link text that describes its destination.) Tj "
                + "0 -24 Td (4. Add useful alternative text to meaningful images.) Tj "
                + "0 -24 Td (5. Check links and controls with the keyboard.) Tj "
                + "0 -36 Td (Practice: review your introduction page, then take the quiz.) Tj ET\n";
        List<String> objects = List.of(
                "<< /Type /Catalog /Pages 2 0 R >>",
                "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                        + "/Resources << /Font << /F1 4 0 R >> >> /Contents 5 0 R >>",
                "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
                "<< /Length " + stream.length() + " >>\nstream\n" + stream + "endstream");
        // Every character is ASCII, so String offsets equal the encoded byte offsets.
        StringBuilder pdf = new StringBuilder("%PDF-1.4\n");
        List<Integer> offsets = new ArrayList<>();
        for (int index = 0; index < objects.size(); index++) {
            offsets.add(pdf.length());
            pdf.append(index + 1).append(" 0 obj\n").append(objects.get(index)).append("\nendobj\n");
        }
        int xref = pdf.length();
        pdf.append("xref\n0 6\n0000000000 65535 f \n");
        offsets.forEach(offset -> pdf.append(String.format(Locale.ROOT, "%010d 00000 n \n", offset)));
        pdf.append("trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        return pdf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    @Override public String getName() { return "file"; }
    @Override public String getOriginalFilename() { return "accessible-page-checklist.pdf"; }
    @Override public String getContentType() { return "application/pdf"; }
    @Override public boolean isEmpty() { return false; }
    @Override public long getSize() { return content.length; }
    @Override public byte[] getBytes() { return content.clone(); }
    @Override public InputStream getInputStream() { return new ByteArrayInputStream(content); }
    @Override public void transferTo(File destination) throws IOException {
        Files.write(destination.toPath(), content);
    }
}
