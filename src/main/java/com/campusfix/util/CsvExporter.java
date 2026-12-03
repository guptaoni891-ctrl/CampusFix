package com.campusfix.util;

import com.campusfix.model.Complaint;
import com.campusfix.model.User;
import com.campusfix.service.AnalyticsSnapshot;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.PriorityAssessment;
import com.campusfix.service.PriorityScorer;
import com.campusfix.service.SlaAssessment;
import com.campusfix.service.TechnicianPerformance;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

/** CSV export using the same calculated metrics shown by the application service. */
public final class CsvExporter {
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private CsvExporter() {
    }

    public static void export(Path file, List<Complaint> tickets, ComplaintService service) throws IOException {
        export(file, tickets, service, null, false);
    }

    public static void export(Path file, List<Complaint> tickets, ComplaintService service, User actor,
                              boolean replaceExisting) throws IOException {
        writeReport(file, replaceExisting, writer -> {
            write(writer, List.of("ID", "Title", "Description", "Category", "Severity", "Location", "Status",
                "Technician ID", "Priority", "Priority Explanation", "SLA Deadline", "SLA Status", "SLA Remaining",
                "Created At", "Updated At", "Assigned Technician", "Completion Date", "Resolution Duration (minutes)",
                "Attachment Count", "Feedback Rating", "Reopening Count"));
            for (Complaint ticket : tickets) {
                PriorityAssessment priority = service.priorityFor(ticket);
                var details = service.complaintReportDetails(actor, ticket);
                SlaAssessment sla = details.sla();
                LocalDateTime completed = sla.resolvedAt();
                write(writer, Arrays.asList(
                    String.valueOf(ticket.getId()), ticket.getTitle(), ticket.getDescription(), ticket.getCategory().name(),
                    ticket.getSeverity().name(), ticket.getLocation(), ticket.getStatus().name(), ticket.getTechnicianId(),
                    String.valueOf(priority.score()), priority.explanation(), TIMESTAMP.format(sla.deadline()),
                    sla.status().name(), sla.remainingText(), TIMESTAMP.format(ticket.getCreatedAt()),
                    TIMESTAMP.format(ticket.getUpdatedAt()), details.technician(),
                    completed == null ? null : TIMESTAMP.format(completed),
                    completed == null ? null : Long.toString(Duration.between(ticket.getCreatedAt(), completed).toMinutes()),
                    Long.toString(details.attachmentCount()),
                    details.feedbackRating() == null ? null : details.feedbackRating().toString(),
                    details.reopeningCount() == null ? null : details.reopeningCount().toString()));
            }
        });
    }

    public static void exportSlaSummary(Path file, AnalyticsSnapshot analytics) throws IOException {
        exportSlaSummary(file, analytics, false);
    }

    public static void exportSlaSummary(Path file, AnalyticsSnapshot analytics, boolean replaceExisting) throws IOException {
        writeReport(file, replaceExisting, writer -> {
            write(writer, List.of("Metric", "Value"));
            write(writer, List.of("Filtered complaints", String.valueOf(analytics.totalComplaints())));
            write(writer, List.of("Overdue unresolved", String.valueOf(analytics.overdueUnresolved())));
            write(writer, List.of("Due soon unresolved", String.valueOf(analytics.dueSoonUnresolved())));
            write(writer, List.of("Known resolved SLA outcomes", String.valueOf(analytics.knownSlaOutcomes())));
            write(writer, List.of("Resolved within SLA", String.valueOf(analytics.slaMet())));
            write(writer, List.of("Resolved after SLA", String.valueOf(analytics.slaBreached())));
            write(writer, List.of("SLA compliance rate",
                analytics.slaComplianceRate().isPresent()
                    ? formatPercent(analytics.slaComplianceRate().getAsDouble()) : "Not available"));
        });
    }

    public static void exportTechnicianSummary(Path file, AnalyticsSnapshot analytics) throws IOException {
        exportTechnicianSummary(file, analytics, false);
    }

    public static void exportTechnicianSummary(Path file, AnalyticsSnapshot analytics, boolean replaceExisting)
            throws IOException {
        writeReport(file, replaceExisting, writer -> {
            write(writer, List.of("Technician ID", "Technician", "Specialization", "Active tickets",
                "Resolved tickets", "Average resolution time", "Overdue active tickets"));
            for (TechnicianPerformance performance : analytics.technicianPerformance()) {
                write(writer, List.of(
                    performance.technician().getId(), performance.technician().getName(),
                    performance.technician().getSpecialty(), String.valueOf(performance.activeTickets()),
                    String.valueOf(performance.resolvedTickets()),
                    performance.averageResolutionDuration().map(CsvExporter::durationText)
                        .orElse("Not available"),
                    String.valueOf(performance.overdueActiveTickets())));
            }
        });
    }

    /** Backwards-compatible export for callers that only provide a priority strategy. */
    public static void export(Path file, List<Complaint> tickets, PriorityScorer scorer) throws IOException {
        LocalDateTime now = LocalDateTime.now();
        writeReport(file, false, writer -> {
            write(writer, List.of("ID", "Title", "Description", "Category", "Severity", "Location", "Status",
                "Technician ID", "Priority", "Created At", "Updated At"));
            for (Complaint ticket : tickets) {
                write(writer, Arrays.asList(
                    String.valueOf(ticket.getId()), ticket.getTitle(), ticket.getDescription(), ticket.getCategory().name(),
                    ticket.getSeverity().name(), ticket.getLocation(), ticket.getStatus().name(),
                    ticket.getTechnicianId(),
                    String.valueOf(scorer.score(ticket, now)), TIMESTAMP.format(ticket.getCreatedAt()),
                    TIMESTAMP.format(ticket.getUpdatedAt())));
            }
        });
    }

    private static void writeReport(Path file, boolean replaceExisting, ReportContent content) throws IOException {
        Path destination = file.toAbsolutePath();
        if (destination.getParent() == null) {
            throw new FileSystemException(file.toString(), null, "Choose a filename for the CSV report.");
        }
        if (replaceExisting && Files.exists(destination, LinkOption.NOFOLLOW_LINKS)
            && !Files.isRegularFile(destination, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileSystemException(file.toString(), null, "The destination is not a regular file.");
        }
        Path temporary = Files.createTempFile(destination.getParent(), ".campusfix-report-", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                content.writeTo(writer);
            }
            if (replaceExisting) {
                try {
                    Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(temporary, destination);
            }
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException | SecurityException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private static void write(BufferedWriter writer, List<String> cells) throws IOException {
        writer.write(String.join(",", cells.stream().map(CsvExporter::csv).toList()));
        writer.write("\r\n");
    }

    private static String csv(String value) {
        String protectedValue = protectFromFormula(value == null ? "" : value);
        return "\"" + protectedValue.replace("\"", "\"\"") + "\"";
    }

    private static String protectFromFormula(String value) {
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if ("=+-@\t\r\n＝＋－＠".indexOf(character) >= 0) return "'" + value;
            if (!Character.isWhitespace(character) && !Character.isSpaceChar(character)
                && Character.getType(character) != Character.FORMAT) break;
        }
        return value;
    }

    @FunctionalInterface
    private interface ReportContent {
        void writeTo(BufferedWriter writer) throws IOException;
    }

    private static String formatPercent(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f%%", value);
    }

    private static String durationText(java.time.Duration duration) {
        long hours = duration.toHours();
        long minutes = duration.minusHours(hours).toMinutes();
        return hours + "h " + minutes + "m";
    }
}
