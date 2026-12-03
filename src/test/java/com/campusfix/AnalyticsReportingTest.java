package com.campusfix;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.ComplaintAttachment;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import com.campusfix.model.User;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.persistence.SqliteTicketEventRepository;
import com.campusfix.persistence.SqliteTicketRepository;
import com.campusfix.persistence.TicketEventRepository;
import com.campusfix.persistence.TicketRepository;
import com.campusfix.service.AnalyticsService;
import com.campusfix.service.AnalyticsSnapshot;
import com.campusfix.service.ComplaintFilter;
import com.campusfix.service.ComplaintQueryService;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.ComplaintSort;
import com.campusfix.service.ReportService;
import com.campusfix.service.ReportType;
import com.campusfix.service.ReportingPeriod;
import com.campusfix.service.SlaStatus;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import com.campusfix.service.WeightedPriorityScorer;
import com.campusfix.util.CsvExporter;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Focused analytics, combined-filtering, authorization, and safe-reporting tests. */
public final class AnalyticsReportingTest {
    private static final Clock CLOCK = Clock.fixed(
        Instant.parse("2026-11-20T12:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 20, 12, 0);

    private AnalyticsReportingTest() {
    }

    public static void run() throws Exception {
        Path directory = Files.createTempDirectory("campusfix-analytics-test-");
        try {
            UserDirectory users = new UserDirectory();
            FileTicketRepository tickets = new FileTicketRepository(directory.resolve("complaints.tsv"));
            FileTicketEventRepository events = new FileTicketEventRepository(directory.resolve("events.tsv"));
            populate(tickets, events);
            TestServices services = services(tickets, events, users);
            User admin = users.login("admin", "demo123");
            User student = users.login("student", "demo123");
            User technician = users.login("tech", "demo123");

            testAggregations(services.analytics(), admin);
            testCombinedFiltersAndSorting(services, admin);
            testAuthorizationAndTechnicianVisibility(services.analytics(), student, technician);
            testSafeCsvReports(directory, services, admin, student);
            testEmptyDataset(directory, users, admin);
            testReportingPeriodsAndReopening(directory, users, admin, technician);
            testFileReload(directory, users, admin);
            testSqliteConsistencyWhenAvailable(directory, users, admin,
                services.analytics().analyze(admin, ComplaintFilter.none()));
            System.out.println("PASS: analytics metrics, reporting periods, reopening, feedback, workload, authorization and CSV reports");
        } finally {
            deleteTree(directory);
        }
    }

    private static void testAggregations(AnalyticsService analytics, User admin) {
        AnalyticsSnapshot snapshot = analytics.analyze(admin, ComplaintFilter.none());
        require(snapshot.totalComplaints() == 7, "Total complaint aggregation");
        require(snapshot.count(Status.OPEN) == 1, "Open count");
        require(snapshot.count(Status.ASSIGNED) == 2, "Assigned count");
        require(snapshot.count(Status.IN_PROGRESS) == 1, "In-progress count");
        require(snapshot.count(Status.RESOLVED) == 3, "Resolved count");
        require(snapshot.activeComplaints() == 4, "Every workflow status except Resolved is active");
        require(snapshot.resolutionRate().isPresent()
            && close(snapshot.resolutionRate().getAsDouble(), 42.857), "Resolution rate");
        require(snapshot.overdueUnresolved() == 1, "Overdue unresolved count");
        require(snapshot.dueSoonUnresolved() == 1, "Due-soon unresolved count");
        require(snapshot.averageResolutionDuration().isPresent()
            && snapshot.averageResolutionDuration().get().equals(Duration.ofMinutes(1110)),
            "Average resolution duration must use only reliable timestamps");
        require(snapshot.knownSlaOutcomes() == 2 && snapshot.slaMet() == 1
            && snapshot.slaBreached() == 1, "Known SLA outcome counts");
        require(snapshot.slaComplianceRate().isPresent()
            && snapshot.slaComplianceRate().getAsDouble() == 50.0,
            "Unknown legacy SLA outcomes must be excluded from compliance rate");
        require(snapshot.categoryCounts().get(Category.ELECTRICAL) == 2,
            "Category distribution");
        require(snapshot.severityCounts().get(Severity.HIGH) == 3,
            "Severity distribution");
        require(snapshot.creationTrend().size() >= 3, "Creation trend aggregation");
        require(snapshot.technicianPerformance().stream()
            .filter(item -> item.technician().getId().equals("T01"))
            .anyMatch(item -> item.activeTickets() == 2 && item.resolvedTickets() == 2
                && item.overdueActiveTickets() == 1
                && item.averageResolutionDuration().isPresent()),
            "Technician active, resolved, overdue, and duration metrics");
    }

    private static void testCombinedFiltersAndSorting(TestServices services, User admin) {
        LocalDate boundary = NOW.minusHours(30).toLocalDate();
        ComplaintFilter combined = new ComplaintFilter(
            Status.RESOLVED, Severity.HIGH, Category.INTERNET,
            boundary, boundary, SlaStatus.RESOLVED_BREACHED, "T01", "network core");
        List<Complaint> filtered = services.query().query(admin, combined, ComplaintSort.PRIORITY_DESC);
        require(filtered.size() == 1 && filtered.get(0).getId() == 5,
            "Multiple filters must combine with inclusive date boundaries");
        AnalyticsSnapshot filteredAnalytics = services.analytics().analyze(admin, combined);
        require(filteredAnalytics.totalComplaints() == 1
            && filteredAnalytics.slaBreached() == 1,
            "Analytics must consistently reflect the selected filters");
        expectValidation(() -> new ComplaintFilter(null, null, null,
            LocalDate.of(2026, 11, 21), LocalDate.of(2026, 11, 20), null, null, null));

        List<Complaint> newest = services.query().query(admin, ComplaintFilter.none(),
            ComplaintSort.CREATED_NEWEST);
        require(newest.get(0).getId() == 7, "Creation-date sorting");
        List<Complaint> deadline = services.query().query(admin, ComplaintFilter.none(),
            ComplaintSort.DEADLINE_EARLIEST);
        require(deadline.get(0).getId() == 6, "SLA deadline sorting");
        List<Complaint> priority = services.query().query(admin, ComplaintFilter.none(),
            ComplaintSort.PRIORITY_DESC);
        require(services.complaints().score(priority.get(0)) >= services.complaints().score(priority.get(1)),
            "Priority sorting");
        List<Complaint> workflow = services.query().query(admin, ComplaintFilter.none(), ComplaintSort.STATUS);
        require(workflow.get(0).getStatus().ordinal() <= workflow.get(1).getStatus().ordinal(),
            "Status sorting");
    }

    private static void testAuthorizationAndTechnicianVisibility(AnalyticsService analytics,
                                                                  User student, User technician) {
        expectValidation(() -> analytics.analyze(student, ComplaintFilter.none()));
        AnalyticsSnapshot technicianSnapshot = analytics.analyze(technician, ComplaintFilter.none());
        require(technicianSnapshot.totalComplaints() == 4,
            "Technicians must see analytics only for currently assigned tickets");
        require(technicianSnapshot.technicianPerformance().size() == 1
            && technicianSnapshot.technicianPerformance().get(0).technician().getId().equals(technician.getId()),
            "Technicians must not receive other technicians' performance data");
    }

    private static void testSafeCsvReports(Path directory, TestServices services,
                                           User admin, User student) throws Exception {
        ReportService reports = new ReportService(
            services.complaints(), services.query(), services.analytics());
        Path complaintsCsv = directory.resolve("complaints-report.csv");
        reports.export(admin, complaintsCsv, ReportType.ALL_COMPLAINTS, ComplaintFilter.none());
        String complaintOutput = Files.readString(complaintsCsv);
        List<List<String>> complaints = readCsv(complaintsCsv);
        List<String> headers = complaints.get(0);
        require(complaints.size() == 8, "CSV must include all seven authorized complaints");
        require(complaintOutput.contains("Priority Explanation")
            && complaintOutput.contains("SLA Deadline"), "Complaint report headings");
        require(complaintOutput.contains("'=SUM(1,2)"),
            "User-entered spreadsheet formulas must be prefixed safely");
        require(complaintOutput.contains("\"\"quoted\"\""), "CSV quote escaping");
        require(complaintOutput.contains("2026-11-20 12:00:00"), "Consistent timestamp format");
        require(!headers.contains("Student ID") && !complaintOutput.contains("demo123")
            && !complaintOutput.contains("S01"), "Reports must omit student identifiers and credentials");
        List<String> open = csvRow(complaints, "7");
        require(open.get(headers.indexOf("Title")).equals("'=SUM(1,2)\n\"quoted\"")
            && open.get(headers.indexOf("Description")).equals("Synthetic analytics data with comma, quote \" and newline.\nSecond line, مقهى ☕.")
            && open.get(headers.indexOf("Location")).equals("'\u00a0+Formula Hall"),
            "A CSV reader must recover protected formulas, embedded quotes, line breaks and Unicode");
        require(open.get(headers.indexOf("Assigned Technician")).isEmpty()
            && open.get(headers.indexOf("Feedback Rating")).isEmpty()
            && open.get(headers.indexOf("Reopening Count")).isEmpty(), "Missing fields should be blank");
        List<String> resolved = csvRow(complaints, "4");
        require(resolved.get(headers.indexOf("Assigned Technician"))
                .equals(new UserDirectory().byId("T01").getName())
            && resolved.get(headers.indexOf("Completion Date")).equals("2026-11-20 10:00:00")
            && resolved.get(headers.indexOf("Resolution Duration (minutes)")).equals("480"),
            "Resolved rows use the assigned technician and the recorded completion timestamp");
        List<String> legacy = csvRow(complaints, "6");
        require(legacy.get(headers.indexOf("Completion Date")).isEmpty()
            && legacy.get(headers.indexOf("Resolution Duration (minutes)")).isEmpty(),
            "An unreliable completion event cannot populate the completion or duration fields");
        try {
            reports.export(admin, complaintsCsv, ReportType.ALL_COMPLAINTS, ComplaintFilter.none());
            throw new AssertionError("Exports must not overwrite an existing file");
        } catch (java.nio.file.FileAlreadyExistsException expected) {
            require(Files.readString(complaintsCsv).equals(complaintOutput), "Existing file must survive");
        }
        Path selection = directory.resolve("selected.csv");
        User technician = new UserDirectory().login("tech", "demo123");
        reports.exportVisibleSelection(technician, selection, List.of(5, 3, 2));
        String selected = Files.readString(selection);
        require(!selected.contains("Plumbing inspection")
            && selected.indexOf("Resolved network core") >= 0
            && selected.indexOf("Resolved network core") < selected.indexOf("Assigned network access"),
            "Selected export must keep display order and exclude out-of-scope records");

        ComplaintFilter onlyOpen = new ComplaintFilter(Status.OPEN, null, null,
            null, null, null, null, null);
        Path filtered = directory.resolve("filtered.csv");
        reports.export(admin, filtered, ReportType.FILTERED_COMPLAINTS, onlyOpen);
        require(readCsv(filtered).equals(List.of(headers, open)),
            "Filtered report must contain only the open complaint");
        reports.exportVisibleSelection(admin, filtered, List.of(5, 2, 5), true);
        require(readCsv(filtered).stream().skip(1).map(row -> row.get(0)).toList().equals(List.of("5", "2")),
            "Confirmed overwrite must replace the entire report with distinct rows in display order");
        testCsvWriteFailures(directory, reports, services.complaints(), admin);

        Path sla = directory.resolve("sla.csv");
        reports.export(admin, sla, ReportType.SLA_SUMMARY, ComplaintFilter.none());
        require(Files.readString(sla).contains("Known resolved SLA outcomes"),
            "SLA summary headings");
        Path technicians = directory.resolve("technicians.csv");
        reports.export(admin, technicians, ReportType.TECHNICIAN_SUMMARY, ComplaintFilter.none());
        require(Files.readString(technicians).contains("Average resolution time"),
            "Technician summary headings");
        expectValidation(() -> {
            try {
                reports.export(student, sla, ReportType.SLA_SUMMARY, ComplaintFilter.none());
            } catch (java.io.IOException exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    private static final Pattern CSV_CELL = Pattern.compile("\"((?:[^\"]|\"\")*)\"(,|\r\n)");

    private static List<List<String>> readCsv(Path path) throws IOException {
        String input = Files.readString(path);
        var matcher = CSV_CELL.matcher(input);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        int offset = 0;
        while (matcher.find()) {
            require(matcher.start() == offset, "Malformed CSV near character " + offset);
            row.add(matcher.group(1).replace("\"\"", "\""));
            offset = matcher.end();
            if (matcher.group(2).equals("\r\n")) {
                require(rows.isEmpty() || row.size() == rows.get(0).size(), "Inconsistent CSV column count");
                rows.add(List.copyOf(row));
                row.clear();
            }
        }
        require(offset == input.length() && row.isEmpty() && !rows.isEmpty(), "Incomplete CSV record");
        return rows;
    }

    private static List<String> csvRow(List<List<String>> rows, String id) {
        return rows.stream().filter(row -> row.get(0).equals(id)).findFirst().orElseThrow();
    }

    private static void testCsvWriteFailures(Path directory, ReportService reports,
                                             ComplaintService complaints, User admin) throws IOException {
        Path missing = directory.resolve("absent").resolve("report.csv");
        expectIoFailure(() -> reports.export(admin, missing, ReportType.ALL_COMPLAINTS, ComplaintFilter.none()));
        require(Files.notExists(missing.getParent()), "An invalid destination must remain untouched");

        Path folder = Files.createDirectory(directory.resolve("folder.csv"));
        expectIoFailure(() -> reports.export(admin, folder, ReportType.ALL_COMPLAINTS, ComplaintFilter.none(), true));
        require(Files.isDirectory(folder), "An invalid overwrite must leave the directory intact");

        Path existing = Files.writeString(directory.resolve("existing.csv"), "Previous report");
        Complaint malformed = complaint(7, "Unpaired surrogate \ud800", Category.OTHER, Severity.LOW,
            NOW, Status.OPEN, null);
        expectIoFailure(() -> CsvExporter.export(existing, List.of(malformed), complaints, admin, true));
        require(Files.readString(existing).equals("Previous report"), "A failed write must preserve an existing report");

        var posix = Files.getFileAttributeView(folder, PosixFileAttributeView.class);
        var dos = Files.getFileAttributeView(existing, DosFileAttributeView.class);
        if (posix != null) {
            var permissions = posix.readAttributes().permissions();
            posix.setPermissions(PosixFilePermissions.fromString("r-x------"));
            try {
                if (!Files.isWritable(folder)) {
                    require(expectIoFailure(() -> reports.export(admin, folder.resolve("denied.csv"),
                        ReportType.ALL_COMPLAINTS, ComplaintFilter.none())) instanceof AccessDeniedException,
                        "An unwritable directory must surface the permission error");
                }
            } finally {
                posix.setPermissions(permissions);
            }
        } else if (dos != null) {
            dos.setReadOnly(true);
            try {
                require(expectIoFailure(() -> reports.export(admin, existing, ReportType.ALL_COMPLAINTS,
                    ComplaintFilter.none(), true)) instanceof AccessDeniedException,
                    "A read-only destination must surface the permission error");
            } finally {
                dos.setReadOnly(false);
            }
            require(Files.readString(existing).equals("Previous report"), "A denied write must preserve the old report");
        }
        try (var files = Files.list(directory)) {
            require(files.noneMatch(path -> path.getFileName().toString().startsWith(".campusfix-report-")),
                "Failed exports must clean up staging files");
        }
    }

    private static IOException expectIoFailure(IoAction action) {
        try {
            action.run();
            throw new AssertionError("Expected a CSV write failure");
        } catch (IOException expected) {
            return expected;
        }
    }

    @FunctionalInterface
    private interface IoAction {
        void run() throws IOException;
    }

    private static void testEmptyDataset(Path directory, UserDirectory users, User admin) throws Exception {
        TestServices empty = services(
            new FileTicketRepository(directory.resolve("empty-complaints.tsv")),
            new FileTicketEventRepository(directory.resolve("empty-events.tsv")), users);
        AnalyticsSnapshot snapshot = empty.analytics().analyze(admin, ComplaintFilter.none());
        require(snapshot.totalComplaints() == 0, "Empty total");
        require(snapshot.resolutionRate().isEmpty(), "Empty resolution rate must be unavailable");
        require(snapshot.averageResolutionDuration().isEmpty(), "Empty resolution duration");
        require(snapshot.slaComplianceRate().isEmpty(), "Empty SLA compliance rate");
        require(snapshot.averageFeedbackRating().isEmpty() && snapshot.reopenedComplaints() == 0
            && snapshot.activeComplaints() == 0 && snapshot.creationTrend().isEmpty()
            && snapshot.technicianPerformance().stream().allMatch(row -> row.activeTickets() == 0),
            "Empty feedback, workload, submissions and active counts");
        Path emptyCsv = directory.resolve("empty.csv");
        new ReportService(empty.complaints(), empty.query(), empty.analytics()).export(
            admin, emptyCsv, ReportType.ALL_COMPLAINTS, ComplaintFilter.none());
        require(readCsv(emptyCsv).size() == 1,
            "Empty complaint report must still contain a clear header");
    }

    private static void testReportingPeriodsAndReopening(Path directory, UserDirectory users, User admin,
                                                         User technician) throws Exception {
        Path ticketFile = directory.resolve("period-complaints.tsv");
        Path eventFile = directory.resolve("period-events.tsv");
        FileTicketRepository tickets = new FileTicketRepository(ticketFile);
        FileTicketEventRepository events = new FileTicketEventRepository(eventFile);
        LocalDateTime oldestInWeek = NOW.toLocalDate().minusDays(6).atStartOfDay();
        LocalDateTime oldestInMonth = NOW.toLocalDate().minusDays(29).atStartOfDay();
        LocalDateTime oldestInQuarter = NOW.toLocalDate().minusDays(89).atStartOfDay();
        LocalDateTime latestResolution = NOW.minusDays(1);
        var original = new ComplaintAttachment(new UUID(0, 1), 1, "private-original.png", 10, "image/png");
        var repair = new ComplaintAttachment(new UUID(0, 2), 1, "private-repair.png", 10, "image/png",
            ComplaintAttachment.EvidenceType.AFTER);
        Complaint repaired = new Complaint(1, "S01", "Repaired after reopening", "Synthetic fixture", "Test building",
            Category.ELECTRICAL, Severity.CRITICAL, oldestInWeek, Status.RESOLVED, "T01", latestResolution,
            List.of(original));
        tickets.save(repaired);
        tickets.save(complaint(2, "Still reopened", Category.PLUMBING, Severity.MEDIUM,
            oldestInWeek.minusSeconds(1), Status.ASSIGNED, "T02"));
        tickets.save(complaint(3, "Missing completion", Category.CLEANING, Severity.LOW,
            oldestInMonth, Status.RESOLVED, "T01"));
        tickets.save(complaint(4, "Future completion", Category.CLEANING, Severity.LOW,
            oldestInQuarter, Status.RESOLVED, "T02"));
        tickets.save(complaint(5, "Unassigned older work", Category.OTHER, Severity.HIGH,
            oldestInQuarter.minusSeconds(1), Status.OPEN, null));
        events.save(new TicketEvent(1, 1, "T01", TicketEventType.TICKET_RESOLVED, oldestInWeek.plusHours(1), null));
        events.save(feedback(2, 1, oldestInWeek.plusHours(1), 2));
        events.save(new TicketEvent(3, 1, "S01", TicketEventType.TICKET_REOPENED, oldestInWeek.plusHours(2), null));
        events.save(new TicketEvent(4, 1, "T01", TicketEventType.TICKET_RESOLVED, oldestInWeek.plusHours(3), null));
        events.save(new TicketEvent(5, 1, "S01", TicketEventType.TICKET_REOPENED, oldestInWeek.plusHours(4), null));
        events.save(new TicketEvent(6, 1, "T01", TicketEventType.TICKET_RESOLVED, latestResolution, null,
            null, List.of(repair)));
        events.save(feedback(7, 1, latestResolution, 4));
        events.save(new TicketEvent(8, 2, "T02", TicketEventType.TICKET_RESOLVED, oldestInWeek.plusHours(1), null));
        events.save(feedback(9, 2, oldestInWeek.plusHours(1), 5));
        events.save(new TicketEvent(10, 2, "S01", TicketEventType.TICKET_REOPENED, oldestInWeek.plusHours(2), null));
        events.save(new TicketEvent(11, 4, "T02", TicketEventType.TICKET_RESOLVED, NOW.plusHours(1), null));

        TestServices reloaded = services(new FileTicketRepository(ticketFile),
            new FileTicketEventRepository(eventFile), users);
        AnalyticsService analytics = reloaded.analytics();
        AnalyticsSnapshot week = analytics.analyze(admin, analytics.creationFilter(ReportingPeriod.LAST_7_DAYS));
        require(week.totalComplaints() == 1 && week.count(Status.RESOLVED) == 1 && week.activeComplaints() == 0
            && week.resolutionRate().orElseThrow() == 100.0 && week.overdueUnresolved() == 0,
            "Only the inclusive seven-day cohort is counted, with a 100% resolution rate");
        require(week.creationTrend().equals(Map.of(oldestInWeek.toLocalDate(), 1L))
            && week.categoryCounts().get(Category.ELECTRICAL) == 1,
            "Submission dates and category follow the selected cohort");
        require(week.reopenedComplaints() == 1 && week.averageFeedbackRating().orElseThrow() == 3.0,
            "Reopened complaints are counted once and ratings from all cycles are included");
        require(week.averageResolutionDuration().orElseThrow().equals(Duration.between(oldestInWeek, latestResolution))
            && week.slaComplianceRate().orElseThrow() == 0.0 && week.slaBreached() == 1,
            "Time and SLA use the recorded completion after the most recent reopening");

        AnalyticsSnapshot month = analytics.analyze(admin, analytics.creationFilter(ReportingPeriod.LAST_30_DAYS));
        require(month.totalComplaints() == 3 && month.count(Status.RESOLVED) == 2 && month.reopenedComplaints() == 2
            && month.overdueUnresolved() == 1 && month.knownSlaOutcomes() == 1,
            "Thirty days includes the boundary, legacy status and overdue reopened work");
        require(month.technicianPerformance().stream().map(row -> row.technician().getId() + ":" + row.activeTickets())
            .toList().equals(List.of("T01:0", "T02:1")), "Only the assigned and currently active complaint adds workload");
        require(month.averageResolutionDuration().equals(week.averageResolutionDuration()),
            "Missing completion and reopened active complaints do not contribute to resolution time");
        AnalyticsSnapshot quarter = analytics.analyze(admin, analytics.creationFilter(ReportingPeriod.LAST_90_DAYS));
        require(quarter.totalComplaints() == 4 && quarter.count(Status.RESOLVED) == 3
            && quarter.knownSlaOutcomes() == 1 && quarter.averageResolutionDuration().equals(week.averageResolutionDuration()),
            "Ninety days includes the boundary and excludes a future completion from SLA and duration");
        AnalyticsSnapshot all = analytics.analyze(admin, analytics.creationFilter(ReportingPeriod.ALL_TIME));
        require(all.totalComplaints() == 5 && all.activeComplaints() == 2 && all.overdueUnresolved() == 2
            && all.resolutionRate().orElseThrow() == 60.0 && close(all.averageFeedbackRating().orElseThrow(), 11.0 / 3),
            "All time includes older unassigned work and actual submitted feedback");
        require(all.technicianPerformance().stream().mapToLong(row -> row.activeTickets()).sum() == 1,
            "Unassigned complaints do not count toward any technician's workload");
        require(analytics.analyze(technician, ComplaintFilter.none()).averageFeedbackRating().isEmpty(),
            "Technician analytics preserve the privacy of student ratings");

        Path summary = directory.resolve("weekly-sla.csv");
        ReportService reports = new ReportService(reloaded.complaints(), reloaded.query(), analytics);
        reports.export(admin, summary, ReportType.SLA_SUMMARY, analytics.creationFilter(ReportingPeriod.LAST_7_DAYS));
        List<String> csv = Files.readAllLines(summary);
        require(csv.contains("\"Filtered complaints\",\"1\"") && csv.contains("\"Overdue unresolved\",\"0\""),
            "The period selector's creation filter also applies in the summary export");

        Path complaintsCsv = directory.resolve("reopened.csv");
        reports.export(admin, complaintsCsv, ReportType.ALL_COMPLAINTS, ComplaintFilter.none());
        List<List<String>> rows = readCsv(complaintsCsv);
        List<String> headers = rows.get(0);
        List<String> completed = csvRow(rows, "1");
        require(completed.get(headers.indexOf("Feedback Rating")).equals("4")
            && completed.get(headers.indexOf("Reopening Count")).equals("2")
            && completed.get(headers.indexOf("Attachment Count")).equals("2")
            && completed.get(headers.indexOf("Completion Date")).equals("2026-11-19 12:00:00"),
            "Report uses the latest rating, counts both photo types and all reopenings, and uses the current completion");
        require(csvRow(rows, "2").get(headers.indexOf("Completion Date")).isEmpty(),
            "An active reopened ticket has no current completion date");
        String exported = Files.readString(complaintsCsv);
        require(!exported.contains("private-original.png") && !exported.contains("private-repair.png")
            && !exported.contains(original.relativePath()) && !exported.contains(repair.relativePath()),
            "CSV includes attachment counts only");
        Path techCsv = directory.resolve("tech-complaints.csv");
        reports.exportVisibleSelection(technician, techCsv, List.of(1, 2));
        List<List<String>> techRows = readCsv(techCsv);
        require(techRows.size() == 2 && csvRow(techRows, "1").get(headers.indexOf("Feedback Rating")).isEmpty(),
            "Technicians cannot export out-of-scope tickets or student ratings");
    }

    private static TicketEvent feedback(long id, int complaintId, LocalDateTime time, int rating) {
        return new TicketEvent(id, complaintId, "S01", TicketEventType.RESOLUTION_CONFIRMED,
            time, null, null, List.of(), rating);
    }

    private static void testFileReload(Path directory, UserDirectory users, User admin) {
        TestServices reloaded = services(
            new FileTicketRepository(directory.resolve("complaints.tsv")),
            new FileTicketEventRepository(directory.resolve("events.tsv")), users);
        require(reloaded.analytics().analyze(admin, ComplaintFilter.none()).totalComplaints() == 7,
            "Analytics must remain consistent after v1 file repository reload");
    }

    private static void testSqliteConsistencyWhenAvailable(Path directory, UserDirectory users,
                                                            User admin, AnalyticsSnapshot fileSnapshot) throws Exception {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException unavailable) {
            System.out.println("NOT VERIFIED: SQLite analytics consistency (org.sqlite.JDBC not on test classpath)");
            return;
        }
        Path database = directory.resolve("analytics.db");
        SqliteTicketRepository tickets = new SqliteTicketRepository(database);
        SqliteTicketEventRepository events = new SqliteTicketEventRepository(database);
        populate(tickets, events);
        AnalyticsSnapshot sqlite = services(tickets, events, users).analytics()
            .analyze(admin, ComplaintFilter.none());
        require(sqlite.equals(fileSnapshot),
            "SQLite analytics must match file-storage analytics");
        System.out.println("PASS: SQLite analytics consistency");
    }

    private static TestServices services(TicketRepository tickets, TicketEventRepository events,
                                         UserDirectory users) {
        ComplaintService complaints = new ComplaintService(
            tickets, events, users, new WeightedPriorityScorer(), CLOCK);
        ComplaintQueryService query = new ComplaintQueryService(complaints);
        return new TestServices(complaints, query, new AnalyticsService(complaints, query, users));
    }

    private static void populate(TicketRepository tickets, TicketEventRepository events) {
        save(tickets, complaint(1, "Critical electrical outage", Category.ELECTRICAL,
            Severity.CRITICAL, NOW.minusHours(5), Status.ASSIGNED, "T01"));
        save(tickets, complaint(2, "Assigned network access", Category.INTERNET,
            Severity.HIGH, NOW.minusHours(23), Status.ASSIGNED, "T01"));
        save(tickets, complaint(3, "Plumbing inspection", Category.PLUMBING,
            Severity.MEDIUM, NOW.minusHours(24), Status.IN_PROGRESS, "T02"));
        save(tickets, complaint(4, "Resolved chair repair", Category.FURNITURE,
            Severity.LOW, NOW.minusHours(10), Status.RESOLVED, "T01"));
        save(tickets, complaint(5, "Resolved network core failure", Category.INTERNET,
            Severity.HIGH, NOW.minusHours(30), Status.RESOLVED, "T01"));
        save(tickets, complaint(6, "Legacy resolved cleaning", Category.CLEANING,
            Severity.MEDIUM, NOW.minusDays(5), Status.RESOLVED, "T02"));
        save(tickets, complaint(7, "=SUM(1,2)\n\"quoted\"", Category.ELECTRICAL,
            Severity.HIGH, NOW, Status.OPEN, null));
        events.save(new TicketEvent(1, 4, "T01", TicketEventType.TICKET_RESOLVED,
            NOW.minusHours(2), "Reliable completion"));
        events.save(new TicketEvent(2, 5, "T01", TicketEventType.TICKET_RESOLVED,
            NOW.minusHours(1), "Reliable late completion"));
        events.save(new TicketEvent(3, 6, "T02", TicketEventType.TICKET_RESOLVED,
            NOW.minusDays(6), "Impossible timestamp before the ticket existed"));
    }

    private static Complaint complaint(int id, String title, Category category, Severity severity,
                                       LocalDateTime created, Status status, String technicianId) {
        return new Complaint(id, "S01", title,
            "Synthetic analytics data with comma, quote \" and newline.\nSecond line, مقهى ☕.",
            id == 7 ? "\u00a0+Formula Hall" : "Test Building " + id,
            category, severity, created, status, technicianId, created);
    }

    private static void save(TicketRepository repository, Complaint complaint) {
        repository.save(complaint);
    }

    private static void expectValidation(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected validation failure");
        } catch (ValidationException expected) {
            // Expected.
        }
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 0.01;
    }

    private static void deleteTree(Path directory) throws Exception {
        try (var paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try { Files.deleteIfExists(path); } catch (Exception ignored) { }
            });
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private record TestServices(
            ComplaintService complaints,
            ComplaintQueryService query,
            AnalyticsService analytics) {
    }
}
