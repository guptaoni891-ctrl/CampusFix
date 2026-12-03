package com.campusfix;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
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
import com.campusfix.service.ComplaintService;
import com.campusfix.service.SlaStatus;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import com.campusfix.service.WeightedPriorityScorer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

final class ResolutionFeedbackTest {
    private static final Instant START = Instant.parse("2026-11-20T08:00:00Z");
    private final UserDirectory users = new UserDirectory();
    private final User student = users.login("student", "demo123");
    private final User otherStudent = users.login("student2", "demo123");
    private final User admin = users.login("admin", "demo123");
    private final User technician = users.login("tech", "demo123");
    private final User otherTechnician = users.login("tech2", "demo123");
    private final Path directory;
    private final boolean sqlite;

    private ResolutionFeedbackTest(Path directory, boolean sqlite) {
        this.directory = directory;
        this.sqlite = sqlite;
    }

    static void run() throws Exception {
        Path directory = Files.createTempDirectory("campusfix-feedback-test-");
        try {
            var offline = new ResolutionFeedbackTest(directory.resolve("file"), false);
            offline.verifyCycles();
            offline.verifyFileReopeningRecovery();
            System.out.println("PASS: file-backed feedback, reopening, SLA, recovery and restart");
            try {
                Class.forName("org.sqlite.JDBC");
            } catch (ClassNotFoundException unavailable) {
                System.out.println("NOT VERIFIED: SQLite feedback and reopening (JDBC driver not on test classpath)");
                return;
            }
            new ResolutionFeedbackTest(directory.resolve("sqlite"), true).verifyCycles();
            System.out.println("PASS: SQLite feedback and reopening across resolution cycles and restart");
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private void verifyCycles() {
        ComplaintService created = open(0);
        Complaint original = create(created);
        int id = original.getId();
        reject(() -> created.reopen(student, id, 0, "The issue persists."));
        reject(() -> created.confirmResolution(student, id, 0, 5, null));
        created.assign(admin, id, users.technicians().get(0));
        created.changeStatus(technician, id, Status.IN_PROGRESS);

        ComplaintService first = open(2);
        resolve(first, technician, id);
        long firstCycle = cycle(first, id);
        for (User unauthorized : List.of(otherStudent, technician, admin)) {
            reject(() -> first.confirmResolution(unauthorized, id, firstCycle, 3, null));
            reject(() -> first.reopen(unauthorized, id, firstCycle, "The issue persists."));
        }
        reject(() -> first.confirmResolution(null, id, firstCycle, 3, null));
        reject(() -> first.confirmResolution(student, id, firstCycle, 0, null));
        reject(() -> first.confirmResolution(student, id, firstCycle, 6, null));
        reject(() -> first.confirmResolution(student, id, firstCycle, 3, "x".repeat(1001)));
        reject(() -> first.reopen(student, id, firstCycle, "  "));
        reject(() -> first.reopen(student, id, firstCycle, "\u2003"));
        reject(() -> first.reopen(student, id, firstCycle, "x".repeat(1001)));
        first.confirmResolution(student, id, firstCycle, 1, null);
        first.addComment(student, id, "Follow-up through the regular comment action.");
        var firstSla = first.slaFor(first.get(admin, id));
        require(firstSla.status() == SlaStatus.RESOLVED_MET && firstSla.resolvedAt().equals(time(2)),
            "First completion must remain the first cycle's SLA outcome");
        require(first.get(student, id).getUpdatedAt().equals(time(2)), "Feedback leaves completion time intact");

        ComplaintService second = open(30);
        reject(() -> second.confirmResolution(student, id, firstCycle, 5, "A duplicate."));
        require(!second.resolutionReview(second.get(student, id)).canConfirm(), "Confirmation survives restart");
        second.reopen(student, id, firstCycle, "  The lamp still flickers.  ");
        reject(() -> second.reopen(student, id, firstCycle, "A duplicate reopening."));
        reject(() -> second.confirmResolution(student, id, firstCycle, 3, null));
        Complaint reopened = second.get(admin, id);
        require(reopened.getStatus() == Status.ASSIGNED && technician.getId().equals(reopened.getTechnicianId())
            && reopened.getCreatedAt().equals(original.getCreatedAt()) && reopened.getUpdatedAt().equals(time(30)),
            "Reopening retains the assignee and creation time and records a new update time");
        require(second.visibleTo(admin).stream().anyMatch(ticket -> ticket.getId() == id),
            "Administrators can find reopened work in their queue");
        var activeReview = second.resolutionReview(reopened);
        require(activeReview.reopened() && activeReview.sla().status() == SlaStatus.OVERDUE
            && activeReview.sla().resolvedAt() == null && activeReview.sla().deadline().equals(firstSla.deadline()),
            "Reopening resumes the original SLA and clears the current completion assessment");
        reject(() -> second.changeStatus(otherTechnician, id, Status.IN_PROGRESS));
        reject(() -> resolve(second, technician, id));
        second.assign(admin, id, users.technicians().get(1));
        reject(() -> second.changeStatus(technician, id, Status.IN_PROGRESS));
        second.changeStatus(otherTechnician, id, Status.IN_PROGRESS);

        ComplaintService third = open(31);
        require(third.resolutionReview(third.get(admin, id)).reopened(), "Reopened indicator survives restart");
        resolve(third, otherTechnician, id);
        long secondCycle = cycle(third, id);
        require(secondCycle != firstCycle && third.resolutionReview(third.get(student, id)).canConfirm(),
            "A new completion makes feedback available again");
        reject(() -> third.confirmResolution(student, id, firstCycle, 4, null));
        reject(() -> third.reopen(student, id, firstCycle, "Stale reopening."));
        third.confirmResolution(student, id, secondCycle, 5, "  Replaced the lamp.\nChecked the wiring.  ");
        third.reopen(student, id, secondCycle, "The fixture failed again.");
        third.changeStatus(otherTechnician, id, Status.IN_PROGRESS);
        resolve(third, otherTechnician, id);
        long thirdCycle = cycle(third, id);
        require(thirdCycle != secondCycle, "Event IDs distinguish cycles within one clock tick");
        third.confirmResolution(student, id, thirdCycle, 3, "   ");

        ComplaintService reloaded = open(32);
        require(!reloaded.resolutionReview(reloaded.get(admin, id)).reopened(), "Completion clears the active marker");
        var lastSla = reloaded.slaFor(reloaded.get(admin, id));
        require(lastSla.status() == SlaStatus.RESOLVED_BREACHED && lastSla.resolvedAt().equals(time(31))
            && lastSla.deadline().equals(firstSla.deadline()), "SLA uses the latest completion at the original deadline");
        List<TicketEvent> history = reloaded.eventsFor(admin, id);
        var repairs = history.stream().filter(event -> event.getEventType() == TicketEventType.TICKET_RESOLVED).toList();
        require(repairs.size() == 3 && repairs.get(0).getTimestamp().equals(time(2)), "Earlier completion is preserved");
        var feedback = history.stream().filter(event -> event.getRating() != null).toList();
        require(feedback.stream().map(TicketEvent::getRating).toList().equals(List.of(1, 5, 3))
            && feedback.get(0).getNote() == null && feedback.get(2).getNote() == null
            && "Replaced the lamp.\nChecked the wiring.".equals(feedback.get(1).getNote()),
            "Every distinct rating and its optional comment survive restart");
        var reopenings = history.stream().filter(event -> event.getEventType() == TicketEventType.TICKET_REOPENED).toList();
        require(reopenings.size() == 2 && reopenings.get(0).getActorId().equals(student.getId())
            && reopenings.get(0).getTimestamp().equals(time(30))
            && "The lamp still flickers.".equals(reopenings.get(0).getNote())
            && "The fixture failed again.".equals(reopenings.get(1).getNote()),
            "Administrators can read both reopening reasons with the student and timestamp");
        require(reloaded.eventsFor(otherTechnician, id).stream().noneMatch(event -> event.getRating() != null),
            "Assigned technicians may view work history but cannot read student ratings or feedback comments");
        reject(() -> reloaded.eventsFor(otherStudent, id));
        reject(() -> reloaded.confirmResolution(student, id, thirdCycle, 4, null));

        var store = tickets();
        int legacyId = store.nextId();
        store.save(new Complaint(legacyId, student.getId(), "Legacy resolved complaint", "Previous report",
            "Workshop", Category.ELECTRICAL, Severity.HIGH, time(0), Status.RESOLVED, null, time(2)));
        ComplaintService legacy = open(32);
        require(legacy.eventsFor(admin, legacyId).isEmpty()
            && legacy.slaFor(legacy.get(admin, legacyId)).status() == SlaStatus.RESOLVED_UNKNOWN,
            "Legacy completed work has unknown SLA history and no fabricated events");
        legacy.reopen(student, legacyId, cycle(legacy, legacyId), "The issue returned.");
        require(legacy.get(admin, legacyId).getStatus() == Status.OPEN
            && legacy.eventsFor(admin, legacyId).size() == 1, "Unassigned legacy work reopens for assignment");
    }

    private void verifyFileReopeningRecovery() {
        ComplaintService setup = open(40);
        Complaint complaint = create(setup);
        int id = complaint.getId();
        setup.assign(admin, id, users.technicians().get(0));
        setup.changeStatus(technician, id, Status.IN_PROGRESS);
        resolve(setup, technician, id);
        long cycle = cycle(setup, id);
        TicketEventRepository stored = events();
        TicketEventRepository failing = new TicketEventRepository() {
            @Override public List<TicketEvent> findByComplaintId(int complaintId) {
                return stored.findByComplaintId(complaintId);
            }
            @Override public long nextId() { return stored.nextId(); }
            @Override public void save(TicketEvent event) { throw new IllegalStateException("Simulated write failure"); }
        };
        try {
            service(tickets(), failing, 41).reopen(student, id, cycle, "The lamp still flickers.");
            throw new AssertionError("Expected reopening write failure");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("resolved state was restored"), "Report the restored status");
        }
        ComplaintService reloaded = open(41);
        Complaint resolved = reloaded.get(admin, id);
        require(resolved.getStatus() == Status.RESOLVED && resolved.getUpdatedAt().equals(time(40)),
            "The previous state and completion timestamp survive a failed reopening write");
        reloaded.reopen(student, id, cycle, "The lamp still flickers.");
        require(reloaded.get(admin, id).getStatus() == Status.ASSIGNED, "A failed reopening can be retried");
    }

    private Complaint create(ComplaintService service) {
        return service.create(student, "Lamp keeps flickering", "The workshop lamp flickers when switched on.",
            "Workshop", Category.ELECTRICAL, Severity.HIGH);
    }

    private void resolve(ComplaintService service, User operator, int id) {
        service.changeStatus(operator, id, Status.RESOLVED, "Replaced the lamp and verified the circuit.");
    }

    private long cycle(ComplaintService service, int id) {
        return service.resolutionReview(service.get(student, id)).cycleId();
    }

    private ComplaintService open(long hours) {
        return service(tickets(), events(), hours);
    }

    private ComplaintService service(TicketRepository tickets, TicketEventRepository events, long hours) {
        Clock clock = Clock.fixed(START.plus(hours, ChronoUnit.HOURS), ZoneOffset.UTC);
        return new ComplaintService(tickets, events, users, new WeightedPriorityScorer(), clock,
            directory.resolve("attachments"));
    }

    private TicketRepository tickets() {
        return sqlite ? new SqliteTicketRepository(directory.resolve("campusfix.db"))
            : new FileTicketRepository(directory.resolve("complaints.tsv"));
    }

    private TicketEventRepository events() {
        return sqlite ? new SqliteTicketEventRepository(directory.resolve("campusfix.db"))
            : new FileTicketEventRepository(directory.resolve("events.tsv"));
    }

    private static LocalDateTime time(long hours) {
        return LocalDateTime.ofInstant(START.plus(hours, ChronoUnit.HOURS), ZoneOffset.UTC);
    }

    private static void reject(Runnable operation) {
        try {
            operation.run();
            throw new AssertionError("Expected validation failure");
        } catch (ValidationException expected) {
            // Expected.
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
