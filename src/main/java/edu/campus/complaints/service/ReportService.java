package edu.campus.complaints.service;

import edu.campus.complaints.security.AppUser;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.openpdf.text.*;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;

/** CSV and PDF exports generated from the same role-scoped queries as the dashboards. */
@Service
public class ReportService {
    static final int MAX_ROWS = 5000;
    private final ComplaintQueryService query;
    private final AnalyticsService analytics;
    private final AppClock clock;

    public ReportService(ComplaintQueryService query, AnalyticsService analytics, AppClock clock) {
        this.query = query;
        this.analytics = analytics;
        this.clock = clock;
    }

    private DateTimeFormatter fmt() { return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(clock.zone()); }

    private String time(Instant i) { return i == null ? "" : fmt().format(i); }

    public String csv(AppUser viewer, ComplaintQueryService.Filter f) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(CsvWriter.row(List.of("Complaint ID", "Title", "Category", "Location", "Priority", "Status", "Overdue",
                "Student", "Register number", "Academic department", "Assigned department", "Submitted", "Due", "Resolved", "Rating")));
        for (var r : query.rows(viewer, f, MAX_ROWS, 0)) {
            sb.append(CsvWriter.row(java.util.Arrays.asList(r.code(), r.title(), r.category(), r.location(), r.priority(), r.status(),
                    r.overdue() ? "Yes" : "No", r.studentName(), r.registerNumber(), r.academicDepartment(),
                    r.departmentName() == null ? "Unassigned" : r.departmentName(), time(r.createdAt()), time(r.dueAt()),
                    time(r.resolvedAt()), r.rating())));
        }
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    public byte[] pdf(AppUser viewer, ComplaintQueryService.Filter f, AnalyticsService.Scope scope) {
        Map<String, Object> summary = analytics.summary(viewer, scope);
        List<Map<String, Object>> depts = analytics.departmentPerformance(viewer, scope);
        List<ComplaintQueryService.Row> rows = query.rows(viewer, f, 500, 0);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 30, 30, 30, 30);
        PdfWriter.getInstance(doc, out);
        doc.open();
        Font h1 = new Font(Font.HELVETICA, 18, Font.BOLD, new Color(15, 23, 42));
        Font h2 = new Font(Font.HELVETICA, 12, Font.BOLD, new Color(59, 91, 219));
        Font small = new Font(Font.HELVETICA, 8);
        Font bold = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
        doc.add(new Paragraph("Campus Complaint Report", h1));
        String range = (scope.from() == null ? "All time" : scope.from().toString()) + " to " + (scope.to() == null ? "today" : scope.to().toString());
        doc.add(new Paragraph("Generated " + time(clock.now()) + " · Period: " + range, small));
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Summary", h2));
        PdfPTable sum = new PdfPTable(5);
        sum.setWidthPercentage(100);
        String[][] cells = {
                {"Total", str(summary.get("total"))}, {"Pending", str(summary.get("pending"))},
                {"In progress", str(summary.get("inProgress"))}, {"Resolved", str(summary.get("resolved"))},
                {"Overdue", str(summary.get("overdue"))}, {"High/critical open", str(summary.get("highPriorityOpen"))},
                {"Avg resolution (h)", str(summary.get("avgResolutionHours"))}, {"Unassigned", str(summary.get("unassigned"))},
                {"Feedback", str(summary.get("feedbackCount"))}, {"Avg rating", str(summary.get("avgRating"))}};
        for (String[] c : cells) {
            PdfPCell cell = new PdfPCell(new Phrase(c[0] + "\n" + c[1], small));
            cell.setPadding(6);
            sum.addCell(cell);
        }
        doc.add(sum);
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Department performance", h2));
        PdfPTable dt = table(new String[]{"Department", "Assigned", "Resolved", "Open", "Overdue", "Avg hours", "Resolution %", "On-time %", "Rating"}, bold);
        for (var d : depts) {
            for (String k : new String[]{"name", "assigned", "resolved", "open", "overdue", "avgResolutionHours", "resolutionRate", "onTimeRate", "avgRating"}) {
                dt.addCell(new Phrase(str(d.get(k)), small));
            }
        }
        doc.add(dt);
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Complaints (" + rows.size() + (rows.size() == 500 ? ", first 500" : "") + ")", h2));
        PdfPTable ct = table(new String[]{"ID", "Title", "Category", "Priority", "Status", "Department", "Submitted", "Resolved"}, bold);
        for (var r : rows) {
            for (String v : new String[]{r.code(), r.title(), r.category(), r.priority(), r.status() + (r.overdue() ? " (overdue)" : ""),
                    r.departmentName() == null ? "Unassigned" : r.departmentName(), time(r.createdAt()), time(r.resolvedAt())}) {
                ct.addCell(new Phrase(v == null ? "" : v, small));
            }
        }
        doc.add(ct);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPTable table(String[] headers, Font font) {
        PdfPTable t = new PdfPTable(headers.length);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : headers) {
            PdfPCell c = new PdfPCell(new Phrase(h, font));
            c.setBackgroundColor(new Color(30, 41, 89));
            c.setPadding(4);
            t.addCell(c);
        }
        return t;
    }

    private static String str(Object o) { return o == null ? "—" : o.toString(); }
}
