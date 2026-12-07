package com.tundalabs.clearance.integration;

import com.tundalabs.clearance.exception.ComponentIntegrationException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

@Component
public class PdfCertificateAdapter {

    public static final String COMPONENT_NAME = "PDF_RENDERER";

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter
            .ofPattern("dd MMMM yyyy, HH:mm 'UTC'", Locale.ENGLISH)
            .withZone(ZoneOffset.UTC);

    public byte[] generateCertificate(
            String applicantFullName,
            String applicantUsername,
            String organizationUnit,
            String purpose,
            Instant approvedAt,
            String approvedBy,
            String verificationCode) {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 56, 56, 64, 64);
            PdfWriter.getInstance(document, outputStream);
            document.addTitle("Official Clearance Certificate");
            document.addAuthor("Clearance Core Service");
            document.setDocumentLanguage("en");
            document.open();

            Font labelFont = new Font(Font.HELVETICA, 10, Font.BOLD);
            Font valueFont = new Font(Font.HELVETICA, 11, Font.NORMAL);
            Font footerFont = new Font(Font.HELVETICA, 9, Font.ITALIC);

            Paragraph title = new Paragraph(
                    "OFFICIAL CLEARANCE CERTIFICATE",
                    new Font(Font.HELVETICA, 22, Font.BOLD));
            title.setAlignment(Element.ALIGN_CENTER);
            title.setSpacingAfter(8);
            document.add(title);

            Paragraph subtitle = new Paragraph(
                    "Digital Certificate and Official Clearance Management System",
                    new Font(Font.HELVETICA, 11, Font.NORMAL));
            subtitle.setAlignment(Element.ALIGN_CENTER);
            subtitle.setSpacingAfter(32);
            document.add(subtitle);

            Paragraph statement = new Paragraph(
                    "This document certifies that the clearance request submitted by",
                    new Font(Font.HELVETICA, 12, Font.NORMAL));
            statement.setAlignment(Element.ALIGN_CENTER);
            statement.setSpacingAfter(14);
            document.add(statement);

            Paragraph applicant = new Paragraph(
                    applicantFullName, new Font(Font.HELVETICA, 18, Font.BOLD));
            applicant.setAlignment(Element.ALIGN_CENTER);
            applicant.setSpacingAfter(24);
            document.add(applicant);

            PdfPTable details = new PdfPTable(2);
            details.setWidthPercentage(100);
            details.setWidths(new float[] {1.4f, 3.6f});
            details.setSpacingAfter(24);
            addDetailRow(details, "Applicant username", applicantUsername, labelFont, valueFont);
            addDetailRow(details, "Organization unit", organizationUnit, labelFont, valueFont);
            addDetailRow(details, "Clearance purpose", purpose, labelFont, valueFont);
            addDetailRow(
                    details,
                    "Approval timestamp",
                    DATE_FORMATTER.format(approvedAt),
                    labelFont,
                    valueFont);
            addDetailRow(details, "Approver", approvedBy, labelFont, valueFont);
            addDetailRow(details, "Verification UUID", verificationCode, labelFont, valueFont);
            document.add(details);

            Paragraph confirmation = new Paragraph(
                    "This certificate is valid and may be verified through the public "
                            + "Clearance Core Service verification endpoint.",
                    new Font(Font.HELVETICA, 11, Font.NORMAL));
            confirmation.setAlignment(Element.ALIGN_CENTER);
            confirmation.setSpacingAfter(18);
            document.add(confirmation);

            Paragraph verification = new Paragraph(
                    "Verification UUID: " + verificationCode, new Font(Font.HELVETICA, 10, Font.BOLD));
            verification.setAlignment(Element.ALIGN_CENTER);
            verification.setSpacingAfter(8);
            document.add(verification);

            Paragraph footer = new Paragraph(
                    "Generated electronically. No handwritten signature is required.", footerFont);
            footer.setAlignment(Element.ALIGN_CENTER);
            document.add(footer);

            document.close();
            return outputStream.toByteArray();
        } catch (DocumentException | IOException exception) {
            throw new ComponentIntegrationException(
                    COMPONENT_NAME, "Unable to render the certificate PDF.", exception);
        }
    }

    private void addDetailRow(
            PdfPTable table,
            String label,
            String value,
            Font labelFont,
            Font valueFont) {
        PdfPCell labelCell = new PdfPCell(new Phrase(label, labelFont));
        labelCell.setPadding(8);
        labelCell.setBackgroundColor(new java.awt.Color(238, 243, 248));
        table.addCell(labelCell);

        PdfPCell valueCell = new PdfPCell(new Phrase(value, valueFont));
        valueCell.setPadding(8);
        table.addCell(valueCell);
    }
}
