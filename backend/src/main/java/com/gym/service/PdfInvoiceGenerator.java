package com.gym.service;

import com.gym.entity.Invoice;
import com.gym.entity.InvoiceLineItem;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class PdfInvoiceGenerator {

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM dd, yyyy HH:mm");

    @Value("${gym.branding.header-title:APEXGYM FITNESS}")
    private String headerTitle = "APEXGYM FITNESS";

    @Value("${gym.branding.contact-line:Nairobi, Kenya | support@apexgym.co.ke}")
    private String contactLine = "Nairobi, Kenya | support@apexgym.co.ke";

    @Value("${gym.branding.tax-line:Official Electronic Membership Receipt}")
    private String taxLine = "Official Electronic Membership Receipt";

    @Value("${gym.branding.terms-line:All memberships include floor access and standard facilities. Fees are subject to gym policy.}")
    private String termsLine = "All memberships include floor access and standard facilities. Fees are subject to gym policy.";

    @Value("${gym.branding.billing-contact-line:For billing enquiries or freeze requests, visit the front desk or contact support.}")
    private String billingContactLine = "For billing enquiries or freeze requests, visit the front desk or contact support.";

    @Value("${gym.payment.currency:KES}")
    private String defaultCurrency = "KES";

    public byte[] generateInvoicePdf(Invoice invoice) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        List<Long> offsets = new ArrayList<>();

        // Helper to escape PDF text
        String memberName = escapePdfText(invoice.getMemberProfile().getUser().getFullName());
        String memberCode = escapePdfText(invoice.getMemberProfile().getMemberCode());
        String memberEmail = escapePdfText(invoice.getMemberProfile().getUser().getEmail());
        String invoiceNumber = escapePdfText(invoice.getInvoiceNumber());
        String issueDate = invoice.getIssueDate() != null ? invoice.getIssueDate().format(DATE_FORMATTER) : "N/A";
        String status = invoice.getStatus().name();
        String currency = invoice.getCurrency() != null ? invoice.getCurrency() : defaultCurrency;

        // Build PDF Content Stream Instructions
        StringBuilder stream = new StringBuilder();

        // Top Header Banner (Dark Navy/Slate Blue)
        stream.append("0.06 0.09 0.16 rg 0 740 595 102 re f\n");

        // Header Accent Stripe
        stream.append("0.24 0.51 0.96 rg 0 736 595 4 re f\n");

        // Gym Title & Tagline (from configuration)
        stream.append("BT /F2 20 Tf 1 1 1 rg 40 788 Td (").append(escapePdfText(headerTitle)).append(") Tj ET\n");
        stream.append("BT /F1 9 Tf 0.75 0.82 0.92 rg 40 770 Td (").append(escapePdfText(contactLine)).append(") Tj ET\n");
        stream.append("BT /F1 8 Tf 0.60 0.70 0.85 rg 40 756 Td (").append(escapePdfText(taxLine)).append(") Tj ET\n");

        // Status Badge
        if ("PAID".equalsIgnoreCase(status)) {
            stream.append("0.06 0.72 0.45 rg 440 770 115 28 re f\n");
            stream.append("BT /F2 12 Tf 1 1 1 rg 468 779 Td (PAID) Tj ET\n");
        } else if ("PAST_DUE".equalsIgnoreCase(status)) {
            stream.append("0.90 0.22 0.27 rg 440 770 115 28 re f\n");
            stream.append("BT /F2 11 Tf 1 1 1 rg 454 779 Td (PAST DUE) Tj ET\n");
        } else {
            stream.append("0.95 0.60 0.07 rg 440 770 115 28 re f\n");
            stream.append("BT /F2 11 Tf 1 1 1 rg 460 779 Td (" + status + ") Tj ET\n");
        }

        // Section: Invoice & Member Info Box
        stream.append("0.96 0.97 0.99 rg 40 620 515 95 re f\n");
        stream.append("0.85 0.88 0.94 RG 1 w 40 620 515 95 re S\n");

        // Invoice Metadata Column
        stream.append("BT /F2 10 Tf 0.15 0.20 0.30 rg 55 692 Td (INVOICE TO:) Tj ET\n");
        stream.append("BT /F2 12 Tf 0.05 0.10 0.20 rg 55 675 Td (" + memberName + ") Tj ET\n");
        stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 55 660 Td (Member ID: " + memberCode + ") Tj ET\n");
        stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 55 645 Td (Email: " + memberEmail + ") Tj ET\n");

        // Right details column
        stream.append("BT /F2 10 Tf 0.15 0.20 0.30 rg 340 692 Td (INVOICE DETAILS:) Tj ET\n");
        stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 340 675 Td (Invoice Number: " + invoiceNumber + ") Tj ET\n");
        stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 340 660 Td (Date Issued: " + issueDate + ") Tj ET\n");
        stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 340 645 Td (Payment Method: " +
                (invoice.getPayment() != null ? invoice.getPayment().getPaymentMethod().name() : "Gateway / Card") + ") Tj ET\n");

        // Table Header
        stream.append("0.12 0.18 0.28 rg 40 575 515 25 re f\n");
        stream.append("BT /F2 9 Tf 1 1 1 rg 55 583 Td (ITEM DESCRIPTION) Tj ET\n");
        stream.append("BT /F2 9 Tf 1 1 1 rg 340 583 Td (QTY) Tj ET\n");
        stream.append("BT /F2 9 Tf 1 1 1 rg 400 583 Td (UNIT PRICE) Tj ET\n");
        stream.append("BT /F2 9 Tf 1 1 1 rg 485 583 Td (AMOUNT) Tj ET\n");

        // Line Items
        int currentY = 550;
        List<InvoiceLineItem> items = invoice.getLineItems();
        if (items == null || items.isEmpty()) {
            // Default line item from plan
            String desc = invoice.getSubscription() != null
                    ? escapePdfText(invoice.getSubscription().getPlan().getName() + " Membership (" + invoice.getSubscription().getPlan().getDurationDays() + " days)")
                    : "Gym Access Membership";
            renderRow(stream, currentY, desc, 1, invoice.getTotalAmount().doubleValue(), invoice.getTotalAmount().doubleValue(), currency, false);
            currentY -= 25;
        } else {
            for (InvoiceLineItem item : items) {
                renderRow(stream, currentY, escapePdfText(item.getDescription()), item.getQuantity(),
                        item.getUnitPrice().doubleValue(), item.getAmount().doubleValue(), currency, item.getIsProratedCredit());
                currentY -= 25;
            }
        }

        // Horizontal Divider Line
        stream.append("0.85 0.88 0.94 RG 1 w 40 " + currentY + " m 555 " + currentY + " l S\n");
        currentY -= 20;

        // Totals Box (Right aligned)
        stream.append("BT /F1 10 Tf 0.35 0.42 0.52 rg 360 " + currentY + " Td (Subtotal:) Tj ET\n");
        stream.append("BT /F1 10 Tf 0.15 0.20 0.30 rg 480 " + currentY + " Td (" + currency + " " + String.format("%.2f", invoice.getSubtotal()) + ") Tj ET\n");
        currentY -= 18;

        if (invoice.getDiscountAmount() != null && invoice.getDiscountAmount().doubleValue() > 0) {
            stream.append("BT /F1 10 Tf 0.06 0.72 0.45 rg 360 " + currentY + " Td (Discount / Credit:) Tj ET\n");
            stream.append("BT /F1 10 Tf 0.06 0.72 0.45 rg 480 " + currentY + " Td (- " + currency + " " + String.format("%.2f", invoice.getDiscountAmount()) + ") Tj ET\n");
            currentY -= 18;
        }

        if (invoice.getTaxAmount() != null && invoice.getTaxAmount().doubleValue() > 0) {
            stream.append("BT /F1 10 Tf 0.35 0.42 0.52 rg 360 " + currentY + " Td (Estimated Tax:) Tj ET\n");
            stream.append("BT /F1 10 Tf 0.15 0.20 0.30 rg 480 " + currentY + " Td (" + currency + " " + String.format("%.2f", invoice.getTaxAmount()) + ") Tj ET\n");
            currentY -= 18;
        }

        // Total Highlight Box
        stream.append("0.94 0.97 1.0 rg 350 " + (currentY - 8) + " 205 28 re f\n");
        stream.append("0.24 0.51 0.96 RG 1 w 350 " + (currentY - 8) + " 205 28 re S\n");
        stream.append("BT /F2 11 Tf 0.10 0.20 0.45 rg 360 " + currentY + " Td (TOTAL PAID:) Tj ET\n");
        stream.append("BT /F2 13 Tf 0.10 0.20 0.45 rg 470 " + currentY + " Td (" + currency + " " + String.format("%.2f", invoice.getTotalAmount()) + ") Tj ET\n");

        // Footer Section
        stream.append("0.85 0.88 0.94 RG 1 w 40 90 m 555 90 l S\n");
        stream.append("BT /F2 9 Tf 0.30 0.35 0.45 rg 40 72 Td (TERMS & POLICIES) Tj ET\n");
        stream.append("BT /F1 8 Tf 0.45 0.50 0.60 rg 40 58 Td (").append(escapePdfText(termsLine)).append(") Tj ET\n");
        stream.append("BT /F1 8 Tf 0.45 0.50 0.60 rg 40 46 Td (").append(escapePdfText(billingContactLine)).append(") Tj ET\n");
        stream.append("BT /F2 8 Tf 0.24 0.51 0.96 rg 40 32 Td (ELECTRONIC RECEIPT VERIFICATION CODE: " +
                invoice.getId().toString().toUpperCase() + ") Tj ET\n");

        byte[] streamBytes = stream.toString().getBytes(StandardCharsets.UTF_8);

        // Assemble PDF file structure
        baos.write("%PDF-1.4\n".getBytes(StandardCharsets.UTF_8));
        baos.write(new byte[] { '%', (byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n' });

        // Object 1: Catalog
        offsets.add((long) baos.size());
        baos.write("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n".getBytes(StandardCharsets.UTF_8));

        // Object 2: Pages
        offsets.add((long) baos.size());
        baos.write("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n".getBytes(StandardCharsets.UTF_8));

        // Object 3: Page
        offsets.add((long) baos.size());
        baos.write(("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595.28 841.89] " +
                "/Resources << /Font << /F1 4 0 R /F2 5 0 R >> >> /Contents 6 0 R >>\nendobj\n").getBytes(StandardCharsets.UTF_8));

        // Object 4: Font Helvetica
        offsets.add((long) baos.size());
        baos.write("4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n".getBytes(StandardCharsets.UTF_8));

        // Object 5: Font Helvetica-Bold
        offsets.add((long) baos.size());
        baos.write("5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>\nendobj\n".getBytes(StandardCharsets.UTF_8));

        // Object 6: Content Stream
        offsets.add((long) baos.size());
        baos.write(("6 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n").getBytes(StandardCharsets.UTF_8));
        baos.write(streamBytes);
        baos.write("\nendstream\nendobj\n".getBytes(StandardCharsets.UTF_8));

        // Cross-Reference Table
        long startXref = baos.size();
        baos.write("xref\n0 7\n".getBytes(StandardCharsets.UTF_8));
        baos.write("0000000000 65535 f \n".getBytes(StandardCharsets.UTF_8));
        for (Long offset : offsets) {
            baos.write(String.format("%010d 00000 n \n", offset).getBytes(StandardCharsets.UTF_8));
        }

        // Trailer
        baos.write("trailer\n<< /Size 7 /Root 1 0 R >>\nstartxref\n".getBytes(StandardCharsets.UTF_8));
        baos.write((startXref + "\n%%EOF\n").getBytes(StandardCharsets.UTF_8));

        return baos.toByteArray();
    }

    private void renderRow(StringBuilder stream, int y, String desc, int qty, double unitPrice, double amount, String currency, boolean isCredit) {
        // Alternating row background
        stream.append("0.98 0.99 1.0 rg 40 " + (y - 5) + " 515 20 re f\n");

        if (isCredit) {
            stream.append("BT /F1 9 Tf 0.06 0.72 0.45 rg 55 " + y + " Td (" + desc + " [CREDIT]) Tj ET\n");
            stream.append("BT /F1 9 Tf 0.06 0.72 0.45 rg 345 " + y + " Td (" + qty + ") Tj ET\n");
            stream.append("BT /F1 9 Tf 0.06 0.72 0.45 rg 405 " + y + " Td (" + currency + " " + String.format("%.2f", unitPrice) + ") Tj ET\n");
            stream.append("BT /F2 9 Tf 0.06 0.72 0.45 rg 485 " + y + " Td (- " + currency + " " + String.format("%.2f", Math.abs(amount)) + ") Tj ET\n");
        } else {
            stream.append("BT /F1 9 Tf 0.15 0.20 0.30 rg 55 " + y + " Td (" + desc + ") Tj ET\n");
            stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 345 " + y + " Td (" + qty + ") Tj ET\n");
            stream.append("BT /F1 9 Tf 0.35 0.42 0.52 rg 405 " + y + " Td (" + currency + " " + String.format("%.2f", unitPrice) + ") Tj ET\n");
            stream.append("BT /F2 9 Tf 0.15 0.20 0.30 rg 485 " + y + " Td (" + currency + " " + String.format("%.2f", amount) + ") Tj ET\n");
        }
    }

    private String escapePdfText(String text) {
        if (text == null) return "";
        return text.replace("\\", "\\\\")
                .replace("(", "\\(")
                .replace(")", "\\)")
                .replaceAll("[^\\x20-\\x7E]", " "); // Keep standard printable ASCII
    }
}
