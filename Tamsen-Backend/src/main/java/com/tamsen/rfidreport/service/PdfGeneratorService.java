package com.tamsen.rfidreport.service;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.*;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.tamsen.rfidreport.model.*;
import com.tamsen.rfidreport.repository.StudentAnswerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * PDF generation service.
 *
 * generateAssessmentResponsePdf()
 *   – Detailed report per attempt (questions, student answers, correct answers, marks).
 *
 * generateCertificatePdf()
 *   – Pass certificate with dynamic placeholders from CertificateTemplate.
 *
 * Library: iText 7 (com.itextpdf:itext7-core)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PdfGeneratorService {

    private static final DeviceRgb HEADER_BG   = new DeviceRgb(41, 82, 145);
    private static final DeviceRgb PASS_GREEN   = new DeviceRgb(39, 174, 96);
    private static final DeviceRgb FAIL_RED     = new DeviceRgb(192, 57, 43);
    private static final DeviceRgb CORRECT_BG   = new DeviceRgb(212, 237, 218);
    private static final DeviceRgb INCORRECT_BG = new DeviceRgb(248, 215, 218);
    private static final DeviceRgb LIGHT_GREY   = new DeviceRgb(245, 245, 245);
    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm");

    private final StudentAnswerRepository studentAnswerRepository;

    // ── Assessment Response PDF ───────────────────────────────────────────────

    public byte[] generateAssessmentResponsePdf(AssessmentAttempt attempt) {
        log.info("[PDF] Generating assessment response PDF attemptId={}", attempt.getId());
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {

            PdfWriter writer   = new PdfWriter(baos);
            PdfDocument pdf    = new PdfDocument(writer);
            Document document  = new Document(pdf, PageSize.A4);
            document.setMargins(36, 36, 36, 36);

            PdfFont bold    = PdfFontFactory.createFont(
                    com.itextpdf.io.font.constants.StandardFonts.HELVETICA_BOLD);
            PdfFont regular = PdfFontFactory.createFont(
                    com.itextpdf.io.font.constants.StandardFonts.HELVETICA);

            Student student    = attempt.getStudent();
            Assessment assessment = attempt.getAssessment();
            Session session    = assessment.getSession();

            // ── Header ────────────────────────────────────────────────────────
            Table headerTable = new Table(UnitValue.createPercentArray(new float[]{1}))
                    .useAllAvailableWidth();
            Cell headerCell = new Cell()
                    .setBackgroundColor(HEADER_BG)
                    .setPadding(12)
                    .add(new Paragraph("Assessment Response Report")
                            .setFont(bold).setFontSize(18)
                            .setFontColor(ColorConstants.WHITE)
                            .setTextAlignment(TextAlignment.CENTER));
            headerTable.addCell(headerCell);
            document.add(headerTable);
            document.add(new Paragraph("\n").setFontSize(4));

            // ── Student & Session info ────────────────────────────────────────
            Table infoTable = new Table(UnitValue.createPercentArray(new float[]{1, 1}))
                    .useAllAvailableWidth()
                    .setBackgroundColor(LIGHT_GREY)
                    .setBorder(new SolidBorder(ColorConstants.LIGHT_GRAY, 1));

            addInfoRow(infoTable, bold, regular, "Student Name", student.getFullName());
            addInfoRow(infoTable, bold, regular, "Email",        student.getEmail());
            addInfoRow(infoTable, bold, regular, "Session",      session.getSessionName());
            addInfoRow(infoTable, bold, regular, "Session Date", session.getSessionDate().toString());
            addInfoRow(infoTable, bold, regular, "Attempt No.",  attempt.getAttemptNumber().toString());
            addInfoRow(infoTable, bold, regular, "Submitted At",
                    attempt.getSubmittedAt() != null
                            ? attempt.getSubmittedAt().format(DATE_FMT) : "-");
            document.add(infoTable);
            document.add(new Paragraph("\n").setFontSize(4));

            // ── Score Summary ─────────────────────────────────────────────────
            boolean passed = Boolean.TRUE.equals(attempt.getPassFlag());
            DeviceRgb resultColor = passed ? PASS_GREEN : FAIL_RED;

            Table scoreTable = new Table(UnitValue.createPercentArray(new float[]{1, 1, 1, 1}))
                    .useAllAvailableWidth();

            addScoreCell(scoreTable, bold, regular,
                    "Score", attempt.getObtainedMarks() + " / " + attempt.getTotalMarks());
            addScoreCell(scoreTable, bold, regular,
                    "Percentage", attempt.getPercentage() + "%");
            addScoreCell(scoreTable, bold, regular,
                    "Correct", String.valueOf(attempt.getCorrectAnswers()));
            Cell resultCell = new Cell().setPadding(10)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setBackgroundColor(resultColor)
                    .add(new Paragraph(passed ? "PASS" : "FAIL")
                            .setFont(bold).setFontSize(14)
                            .setFontColor(ColorConstants.WHITE));
            scoreTable.addCell(resultCell);
            document.add(scoreTable);
            document.add(new Paragraph("\n").setFontSize(6));

            // ── Questions & Answers ───────────────────────────────────────────
            document.add(new Paragraph("Question Details")
                    .setFont(bold).setFontSize(13).setMarginBottom(6));

            List<StudentAnswer> studentAnswers =
                    studentAnswerRepository.findByAttemptId(attempt.getId());

            int qNo = 1;
            for (StudentAnswer sa : studentAnswers) {
                Question q = sa.getQuestion();

                boolean isCorrect = Boolean.TRUE.equals(sa.getIsCorrect());
                DeviceRgb rowBg   = isCorrect ? CORRECT_BG : INCORRECT_BG;

                Table qTable = new Table(UnitValue.createPercentArray(new float[]{1}))
                        .useAllAvailableWidth()
                        .setMarginBottom(8);

                // Question text
                qTable.addCell(new Cell()
                        .setBackgroundColor(rowBg)
                        .setPadding(8)
                        .add(new Paragraph("Q" + qNo + ". " + q.getQuestionText())
                                .setFont(bold).setFontSize(10)));

                // Answers row
                Table ansRow = new Table(UnitValue.createPercentArray(new float[]{1, 1, 1}))
                        .useAllAvailableWidth();
                ansRow.addCell(infoCell(bold, regular, "Your Answer",
                        sa.getStudentAnswer() != null ? sa.getStudentAnswer() : "(Skipped)"));
                ansRow.addCell(infoCell(bold, regular, "Correct Answer", q.getCorrectAnswer()));
                ansRow.addCell(infoCell(bold, regular, "Marks",
                        sa.getMarksAwarded() + " / " + q.getMarks()));

                qTable.addCell(new Cell().setPaddingLeft(8).setPaddingRight(8)
                        .setPaddingBottom(4).add(ansRow));
                document.add(qTable);
                qNo++;
            }

            document.close();
            log.info("[PDF] Assessment response PDF generated {} bytes", baos.size());
            return baos.toByteArray();

        } catch (Exception ex) {
            log.error("[PDF] Failed to generate assessment response PDF: {}", ex.getMessage(), ex);
            throw new RuntimeException("PDF generation failed: " + ex.getMessage(), ex);
        }
    }

    // ── Certificate PDF ───────────────────────────────────────────────────────

    public byte[] generateCertificatePdf(AssessmentAttempt attempt,
                                         Certificate certificate,
                                         CertificateTemplate template) {
        log.info("[PDF] Generating certificate PDF attemptId={} certNo={}",
                attempt.getId(), certificate.getCertificateNumber());
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {

            PdfWriter  writer   = new PdfWriter(baos);
            PdfDocument pdf     = new PdfDocument(writer);
            Document document   = new Document(pdf, PageSize.A4.rotate()); // Landscape
            document.setMargins(50, 50, 50, 50);

            PdfFont bold    = PdfFontFactory.createFont(
                    com.itextpdf.io.font.constants.StandardFonts.HELVETICA_BOLD);
            PdfFont regular = PdfFontFactory.createFont(
                    com.itextpdf.io.font.constants.StandardFonts.HELVETICA);
            PdfFont italic  = PdfFontFactory.createFont(
                    com.itextpdf.io.font.constants.StandardFonts.HELVETICA_OBLIQUE);

            Student    student    = attempt.getStudent();
            Assessment assessment = attempt.getAssessment();
            Session    session    = assessment.getSession();

            String title  = template != null ? template.getCertificateTitle()
                    : "Certificate of Completion";
            String footer = template != null ? template.getFooterText()
                    : "Issued by Assessment Management System";

            // ── Border ────────────────────────────────────────────────────────
            document.add(new Paragraph(" "));

            // ── Title ─────────────────────────────────────────────────────────
            document.add(new Paragraph(title)
                    .setFont(bold).setFontSize(28)
                    .setFontColor(HEADER_BG)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginBottom(10));

            document.add(new Paragraph("This is to certify that")
                    .setFont(regular).setFontSize(14)
                    .setTextAlignment(TextAlignment.CENTER));

            // ── Student name ──────────────────────────────────────────────────
            document.add(new Paragraph(student.getFullName())
                    .setFont(bold).setFontSize(26)
                    .setFontColor(new DeviceRgb(44, 62, 80))
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginTop(8).setMarginBottom(8));

            document.add(new Paragraph(
                    "has successfully completed the assessment for")
                    .setFont(regular).setFontSize(13)
                    .setTextAlignment(TextAlignment.CENTER));

            document.add(new Paragraph(session.getSessionName())
                    .setFont(bold).setFontSize(18)
                    .setFontColor(HEADER_BG)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginTop(4).setMarginBottom(16));

            // ── Score ─────────────────────────────────────────────────────────
            document.add(new Paragraph("with a score of " + attempt.getPercentage() + "%")
                    .setFont(italic).setFontSize(14)
                    .setFontColor(PASS_GREEN)
                    .setTextAlignment(TextAlignment.CENTER));

            document.add(new Paragraph(" ").setFontSize(8));

            // ── Certificate details ───────────────────────────────────────────
            Table detailsTable = new Table(UnitValue.createPercentArray(new float[]{1, 1, 1}))
                    .useAllAvailableWidth().setMarginTop(20);

            detailsTable.addCell(new Cell().setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                    .setTextAlignment(TextAlignment.CENTER)
                    .add(new Paragraph("Certificate No.").setFont(bold).setFontSize(10))
                    .add(new Paragraph(certificate.getCertificateNumber())
                            .setFont(regular).setFontSize(10)));

            detailsTable.addCell(new Cell().setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                    .setTextAlignment(TextAlignment.CENTER)
                    .add(new Paragraph("Issue Date").setFont(bold).setFontSize(10))
                    .add(new Paragraph(certificate.getIssueDate().toString())
                            .setFont(regular).setFontSize(10)));

            detailsTable.addCell(new Cell().setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                    .setTextAlignment(TextAlignment.CENTER)
                    .add(new Paragraph("Session Date").setFont(bold).setFontSize(10))
                    .add(new Paragraph(session.getSessionDate().toString())
                            .setFont(regular).setFontSize(10)));

            document.add(detailsTable);

            // ── Footer ────────────────────────────────────────────────────────
            document.add(new Paragraph(" ").setFontSize(12));
            document.add(new Paragraph(footer)
                    .setFont(italic).setFontSize(10)
                    .setFontColor(ColorConstants.GRAY)
                    .setTextAlignment(TextAlignment.CENTER));

            document.close();
            log.info("[PDF] Certificate PDF generated {} bytes", baos.size());
            return baos.toByteArray();

        } catch (Exception ex) {
            log.error("[PDF] Failed to generate certificate PDF: {}", ex.getMessage(), ex);
            throw new RuntimeException("Certificate PDF generation failed: " + ex.getMessage(), ex);
        }
    }

    // ── Helper cells ─────────────────────────────────────────────────────────

    private void addInfoRow(Table t, PdfFont bold, PdfFont regular, String label, String value) {
        t.addCell(new Cell().setPadding(6).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                .add(new Paragraph(label).setFont(bold).setFontSize(9)));
        t.addCell(new Cell().setPadding(6).setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                .add(new Paragraph(value != null ? value : "-").setFont(regular).setFontSize(9)));
    }

    private void addScoreCell(Table t, PdfFont bold, PdfFont regular, String label, String value) {
        t.addCell(new Cell().setPadding(10).setTextAlignment(TextAlignment.CENTER)
                .add(new Paragraph(label).setFont(bold).setFontSize(9))
                .add(new Paragraph(value).setFont(regular).setFontSize(13)));
    }

    private Cell infoCell(PdfFont bold, PdfFont regular, String label, String value) {
        return new Cell().setPadding(4)
                .setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                .add(new Paragraph(label).setFont(bold).setFontSize(8))
                .add(new Paragraph(value != null ? value : "-")
                        .setFont(regular).setFontSize(9));
    }
}
