package com.campusfix;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.ComplaintAttachment.EvidenceType;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import com.campusfix.model.User;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.InMemoryTicketEventRepository;
import com.campusfix.persistence.SqliteTicketRepository;
import com.campusfix.persistence.SqliteTicketEventRepository;
import com.campusfix.persistence.TicketEventRepository;
import com.campusfix.persistence.TicketRepository;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import com.campusfix.service.WeightedPriorityScorer;
import com.campusfix.ui.SelectedPhotosTest;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import javax.imageio.ImageIO;

final class ComplaintAttachmentTest {
    private final UserDirectory users = new UserDirectory();
    private final User student = users.login("student", "demo123");
    private final User otherStudent = users.login("student2", "demo123");
    private final User admin = users.login("admin", "demo123");
    private final User technician = users.login("tech", "demo123");
    private final User otherTechnician = users.login("tech2", "demo123");

    static void run() throws Exception {
        Path directory = Files.createTempDirectory("campusfix-photos-test-");
        try {
            new ComplaintAttachmentTest().exercise(directory);
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private void exercise(Path directory) throws Exception {
        var image = new BufferedImage(120, 80, BufferedImage.TYPE_INT_RGB);
        Path png = directory.resolve("Water heater café.PNG");
        Path jpeg = directory.resolve("Water heater.jpeg");
        Path jpg = directory.resolve("Water heater.jpg");
        require(ImageIO.write(image, "PNG", png.toFile()) && ImageIO.write(image, "JPEG", jpeg.toFile()),
            "The JDK must provide PNG and JPEG fixture writers");
        Files.copy(jpeg, jpg);
        List<Path> sources = List.of(png, jpeg, jpg);

        Path tickets = directory.resolve("complaints.tsv");
        Path managed = directory.resolve("attachments");
        ComplaintService service = service(new FileTicketRepository(tickets), managed);
        Complaint plain = create(service, student, List.of());
        require(plain.getAttachments().isEmpty() && Files.notExists(managed), "Photographs are optional");
        var draft = service.previewSelectedPhoto(student, png);
        require(draft.filename().equals(png.getFileName().toString()) && draft.sizeBytes() == Files.size(png)
            && draft.image().getWidth() == 120, "Selection must preview the correct file, size, and image");
        SelectedPhotosTest.run(sources, draft);

        expectValidation("three", () -> create(service, student, List.of(png, jpeg, jpg, png)));
        Path unsupported = Files.copy(png, directory.resolve("unsupported.gif"));
        expectValidation("JPG, JPEG, or PNG", () -> create(service, student, List.of(unsupported)));
        Path mislabeled = Files.copy(png, directory.resolve("mislabeled.jpg"));
        expectValidation("match", () -> create(service, student, List.of(mislabeled)));
        Path oversized = Files.write(directory.resolve("oversized.png"), new byte[5 * 1024 * 1024 + 1]);
        expectValidation("5 MB", () -> create(service, student, List.of(oversized)));
        byte[] pngBytes = Files.readAllBytes(png);
        Path damaged = Files.write(directory.resolve("damaged.png"), Arrays.copyOf(pngBytes, pngBytes.length - 12));
        expectValidation("corrupted", () -> create(service, student, List.of(png, damaged)));
        Path text = Files.writeString(directory.resolve("unreadable.png"), "Text cannot be opened as an image");
        expectValidation("readable", () -> service.previewSelectedPhoto(student, text));
        byte[] jpegBytes = Files.readAllBytes(jpeg);
        Path damagedJpeg = Files.write(directory.resolve("damaged.jpg"), Arrays.copyOf(jpegBytes, jpegBytes.length - 2));
        expectValidation("corrupted", () -> create(service, student, List.of(damagedJpeg)));
        expectValidation("Only students", () -> create(service, admin, List.of(png)));
        expectValidation("Only students", () -> service.previewSelectedPhoto(technician, png));
        require(service.all().size() == 1 && Files.notExists(managed),
            "Rejected submissions must leave the ticket and photo stores untouched");

        Complaint one = create(service, student, List.of(png));
        Complaint three = create(service, student, sources);
        require(one.getAttachments().size() == 1 && three.getAttachments().size() == 3, "Save one and three photos");
        var first = three.getAttachments().get(0);
        require(first.originalFilename().equals(draft.filename()) && first.sizeBytes() == draft.sizeBytes()
            && first.contentType().equals("image/png"), "Preserve original photo metadata");
        require(Files.mismatch(png, managed.resolve(first.relativePath())) == -1, "Copy the original image bytes");
        Path managedImage = managed.resolve(first.relativePath());
        expectValidation("outside CampusFix", () -> service.previewSelectedPhoto(otherStudent, managedImage));
        expectValidation("outside CampusFix", () -> create(service, otherStudent, List.of(managedImage)));
        require(three.getAttachments().stream().map(photo -> photo.relativePath()).distinct().count() == 3,
            "Managed names must be unique");
        expectValidation("not authorized", () -> service.attachmentImage(technician, three.getId(), first.id()));
        expectValidation("not authorized", () -> service.attachmentImage(otherStudent, three.getId(), first.id()));
        expectValidation("not found", () -> service.attachmentImage(admin, one.getId(), first.id()));
        require(service.attachmentImage(admin, three.getId(), first.id()).isPresent(), "Admin image access");
        require(service.attachmentImage(student, three.getId(), first.id()).isPresent(), "Owner image access");

        service.assign(admin, three.getId(), users.technicians().get(0));
        service.changeStatus(technician, three.getId(), Status.IN_PROGRESS);
        require(service.attachmentImage(technician, three.getId(), first.id()).isPresent(), "Assignee image access");
        expectValidation("not authorized",
            () -> service.attachmentImage(otherTechnician, three.getId(), first.id()));
        service.assign(admin, three.getId(), users.technicians().get(1));
        expectValidation("not authorized", () -> service.attachmentImage(technician, three.getId(), first.id()));

        testSaveFailures(directory, png);
        testRepairEvidence(directory, sources, damaged);
        testSqlite(directory, png);
        Files.delete(png);
        ComplaintService reopened = service(new FileTicketRepository(tickets), managed);
        require(reopened.get(student, plain.getId()).getAttachments().isEmpty(), "v1 row in a mixed v1/v2 store");
        require(reopened.get(admin, three.getId()).getAttachments().equals(three.getAttachments()),
            "Attachment metadata and order must survive a reload and workflow updates");
        require(reopened.attachmentImage(otherTechnician, three.getId(), first.id()).isPresent(),
            "Reloaded photos must be readable after the original file is removed");
        Files.delete(managed.resolve(first.relativePath()));
        require(reopened.attachmentImage(admin, three.getId(), first.id()).isEmpty(),
            "A missing image must be reported as unavailable");
        var second = three.getAttachments().get(1);
        require(reopened.attachmentImage(admin, three.getId(), second.id()).isPresent(),
            "Other images remain available when an attachment is missing");
        Files.writeString(managed.resolve(second.relativePath()), "Unreadable replacement");
        require(reopened.attachmentImage(admin, three.getId(), second.id()).isEmpty(),
            "An unreadable managed image must be reported as unavailable");
        System.out.println("PASS: photo selection/removal, validation, permissions, managed copies, reload and failure cleanup");
    }

    private void testRepairEvidence(Path directory, List<Path> sources, Path invalid) throws Exception {
        Path ticketPath = directory.resolve("repairs.tsv");
        Path eventPath = directory.resolve("repair-events.tsv");
        Path managed = directory.resolve("repair-photos");
        var tickets = new FileTicketRepository(ticketPath);
        var events = new FileTicketEventRepository(eventPath);
        var service = repairService(tickets, events, managed);
        Path source = sources.get(0);
        Complaint original = create(service, student, List.of(source));
        int id = original.getId();
        var before = original.getAttachments().get(0);
        require(before.evidenceType() == EvidenceType.BEFORE, "Original photographs are before evidence");
        String resolution = "Replaced the housing and checked for leaks.";
        expectValidation("Invalid transition", () -> service.previewRepairPhoto(admin, id, source));
        service.assign(admin, id, users.technicians().get(0));
        service.changeStatus(technician, id, Status.IN_PROGRESS);
        expectValidation("Students cannot", () -> service.resolve(student, id, resolution, null, sources));
        expectValidation("assigned to you", () -> service.resolve(otherTechnician, id, resolution, null, sources));
        expectValidation("assigned to you", () -> service.previewRepairPhoto(otherTechnician, id, source));
        require(service.previewRepairPhoto(technician, id, source).sizeBytes() == Files.size(source),
            "Assigned technician can preview with the same validator");
        expectValidation("three", () -> service.resolve(technician, id, resolution, null,
            List.of(source, source, source, source)));
        expectValidation("corrupted", () -> service.resolve(technician, id, resolution, null, List.of(source, invalid)));
        expectValidation("Resolution note", () -> service.resolve(technician, id, "", null, sources));
        expectValidation("Repair note", () -> service.resolve(technician, id, resolution, "x".repeat(1001), sources));
        require(service.get(student, id).getStatus() == Status.IN_PROGRESS && managedFiles(managed) == 1,
            "Rejected resolutions leave status and original photos intact");

        TicketRepository failingTickets = new TicketRepository() {
            @Override public List<Complaint> findAll() { return tickets.findAll(); }
            @Override public int nextId() { return tickets.nextId(); }
            @Override public void save(Complaint ticket) { throw new IllegalStateException("Simulated ticket failure"); }
            @Override public String mode() { return tickets.mode(); }
        };
        expectSaveFailure("Simulated ticket failure", () -> repairService(failingTickets, events, managed)
            .resolve(technician, id, resolution, null, sources));
        require(service.get(student, id).getStatus() == Status.IN_PROGRESS && managedFiles(managed) == 1
            && events.findByComplaintId(id).size() == 3, "Failed status save removes only the new repair copies");

        service.resolve(technician, id, resolution, "  Tested under load.  ", sources);
        TicketEvent firstRepair = repairs(service, id).get(0);
        require(resolution.equals(firstRepair.getNote()) && "Tested under load.".equals(firstRepair.getRepairNote())
            && firstRepair.getTimestamp().equals(service.get(student, id).getUpdatedAt()),
            "Resolution event stores both notes and the completion timestamp");
        require(firstRepair.getRepairPhotographs().size() == 3, "Three photos may be attached per repair");
        for (int index = 0; index < sources.size(); index++) {
            var after = firstRepair.getRepairPhotographs().get(index);
            require(after.evidenceType() == EvidenceType.AFTER && !after.id().equals(before.id())
                && Files.mismatch(sources.get(index), managed.resolve(after.relativePath())) == -1,
                "Repair files preserve original bytes and use a new storage name");
            require(service.attachmentImage(student, id, after.id()).isPresent()
                && service.attachmentImage(admin, id, after.id()).isPresent()
                && service.attachmentImage(technician, id, after.id()).isPresent(),
                "Each authorized role can view repair evidence");
            expectValidation("not authorized", () -> service.attachmentImage(otherStudent, id, after.id()));
            expectValidation("not authorized", () -> service.attachmentImage(otherTechnician, id, after.id()));
        }
        expectValidation("Invalid transition", () -> service.resolve(technician, id, resolution, null, sources));

        long cycle = service.resolutionReview(service.get(student, id)).cycleId();
        service.reopen(student, id, cycle, "The housing is leaking again.");
        service.changeStatus(technician, id, Status.IN_PROGRESS);
        service.resolve(admin, id, "Verified the second repair.", null, List.of(source));
        var restarted = repairService(new FileTicketRepository(ticketPath), new FileTicketEventRepository(eventPath), managed);
        var savedRepairs = repairs(restarted, id);
        require(savedRepairs.size() == 2 && savedRepairs.get(0).getEventId() == firstRepair.getEventId()
            && savedRepairs.get(0).getRepairPhotographs().equals(firstRepair.getRepairPhotographs())
            && savedRepairs.get(1).getRepairPhotographs().size() == 1
            && savedRepairs.get(1).getRepairNote() == null, "Each repair retains its own evidence across a restart");
        for (TicketEvent event : savedRepairs) {
            for (var attachment : event.getRepairPhotographs()) {
                require(restarted.attachmentImage(student, id, attachment.id()).isPresent(),
                    "Repair previews survive reopening the application");
            }
        }
        require(restarted.get(student, id).getAttachments().equals(List.of(before))
            && restarted.attachmentImage(student, id, before.id()).isPresent()
            && managedFiles(managed) == 5, "Successive repairs preserve all images and original metadata");

        Complaint noPhotos = create(service, otherStudent, List.of());
        service.assign(admin, noPhotos.getId(), users.technicians().get(0));
        service.changeStatus(technician, noPhotos.getId(), Status.IN_PROGRESS);
        service.resolve(technician, noPhotos.getId(), resolution, "", List.of());
        var plain = repairs(service, noPhotos.getId()).get(0);
        require(plain.getRepairNote() == null && plain.getRepairPhotographs().isEmpty(),
            "A resolution can omit both optional inputs");

        Complaint partial = create(service, student, List.of(source));
        service.assign(admin, partial.getId(), users.technicians().get(0));
        service.changeStatus(technician, partial.getId(), Status.IN_PROGRESS);
        TicketEventRepository failingEvents = new TicketEventRepository() {
            @Override public List<TicketEvent> findByComplaintId(int ticketId) { return events.findByComplaintId(ticketId); }
            @Override public long nextId() { return events.nextId(); }
            @Override public void save(TicketEvent event) { throw new IllegalStateException("Simulated event failure"); }
        };
        expectSaveFailure("was saved, but its activity event could not be recorded",
            () -> repairService(tickets, failingEvents, managed)
                .resolve(technician, partial.getId(), resolution, null, sources));
        require(service.get(student, partial.getId()).getStatus() == Status.RESOLVED && managedFiles(managed) == 6
            && repairs(service, partial.getId()).isEmpty(), "File-mode partial write cleans unrecorded repair images");
        System.out.println("PASS: repair photo permissions, validation, cleanup, optional inputs and successive repairs");
    }

    private List<TicketEvent> repairs(ComplaintService service, int id) {
        return service.eventsFor(admin, id).stream()
            .filter(event -> event.getEventType() == TicketEventType.TICKET_RESOLVED).toList();
    }

    private static long managedFiles(Path directory) throws Exception {
        try (var files = Files.walk(directory)) {
            return files.filter(Files::isRegularFile).count();
        }
    }

    private void testSaveFailures(Path directory, Path png) throws Exception {
        Path failed = directory.resolve("failed-save");
        Path blockedTicketPath = Files.createDirectory(directory.resolve("blocked-ticket-path"));
        Files.writeString(blockedTicketPath.resolve("keep.txt"), "Existing content");
        Path notYetPresent = directory.resolve("record.tsv");
        var repository = new FileTicketRepository(notYetPresent);
        Files.move(blockedTicketPath, notYetPresent);
        ComplaintService failing = service(repository, failed);
        try {
            create(failing, student, List.of(png));
            throw new AssertionError("Expected complaint save failure");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("Unable to save complaint file"), "Report complaint save error");
        }
        try (var paths = Files.walk(failed)) {
            require(paths.noneMatch(Files::isRegularFile), "A failed ticket save must discard copied files");
        }

        Path attachmentRoot = directory.resolve("partial-history-attachments");
        var tickets = new FileTicketRepository(directory.resolve("partial-history.tsv"));
        TicketEventRepository failingHistory = new TicketEventRepository() {
            @Override public List<TicketEvent> findByComplaintId(int id) { return List.of(); }
            @Override public long nextId() { return 1; }
            @Override public void save(TicketEvent event) { throw new IllegalStateException("Simulated event failure"); }
        };
        var partial = new ComplaintService(tickets, failingHistory, users, new WeightedPriorityScorer(), clock(),
            attachmentRoot);
        try {
            create(partial, student, List.of(png));
            throw new AssertionError("Expected event save failure");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains("was saved"), "Report successful ticket write despite event failure");
            var saved = tickets.findAll().get(0);
            require(partial.attachmentImage(admin, saved.getId(), saved.getAttachments().get(0).id()).isPresent(),
                "Keep the images of a complaint that was already saved");
        }
    }

    private void testSqlite(Path directory, Path source) throws Exception {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException unavailable) {
            System.out.println("NOT VERIFIED: SQLite photo metadata migration/reload (JDBC driver not on test classpath)");
            return;
        }
        Path database = directory.resolve("legacy.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                CREATE TABLE complaints (
                  id INTEGER PRIMARY KEY, student_id TEXT NOT NULL, title TEXT NOT NULL,
                  description TEXT NOT NULL, location TEXT NOT NULL, category TEXT NOT NULL,
                  severity TEXT NOT NULL, created_at TEXT NOT NULL, status TEXT NOT NULL,
                  technician_id TEXT, updated_at TEXT NOT NULL)
                """);
            statement.executeUpdate("""
                INSERT INTO complaints VALUES
                (1001, 'S01', 'Legacy ticket', 'Existing description', 'Room A', 'OTHER', 'LOW',
                '2026-01-01T10:00', 'OPEN', NULL, '2026-01-01T10:00')
                """);
            statement.executeUpdate("""
                CREATE TABLE complaint_events (
                  event_id INTEGER PRIMARY KEY, complaint_id INTEGER NOT NULL, actor_id TEXT NOT NULL,
                  event_type TEXT NOT NULL, event_timestamp TEXT NOT NULL, note TEXT)
                """);
            statement.executeUpdate("""
                INSERT INTO complaint_events VALUES
                (1, 1001, 'S01', 'COMMENT_ADDED', '2026-01-01T10:01', 'Legacy comment')
                """);
        }
        Path managed = directory.resolve("sqlite-attachments");
        ComplaintService migrated = repairService(new SqliteTicketRepository(database),
            new SqliteTicketEventRepository(database), managed);
        require(migrated.get(admin, 1001).getAttachments().isEmpty(), "SQLite legacy row must survive migration");
        var legacyEvent = migrated.eventsFor(admin, 1001).get(0);
        require("Legacy comment".equals(legacyEvent.getNote()) && legacyEvent.getRepairNote() == null
            && legacyEvent.getRepairPhotographs().isEmpty(), "SQLite event migration preserves the old note");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                CREATE TRIGGER reject_test_creation BEFORE INSERT ON complaint_events
                WHEN NEW.event_type = 'TICKET_CREATED'
                BEGIN SELECT RAISE(ABORT, 'simulated creation event failure'); END
                """);
            expectSaveFailure("Database complaint and activity write error",
                () -> create(migrated, student, List.of(source)));
            require(migrated.all().size() == 1 && managedFiles(managed) == 0,
                "A failed SQLite creation event must roll back the complaint and remove its copied photos");
            statement.executeUpdate("DROP TRIGGER reject_test_creation");
        }
        Complaint saved = create(migrated, student, List.of(source));
        migrated.assign(admin, saved.getId(), users.technicians().get(0));
        migrated.changeStatus(technician, saved.getId(), Status.IN_PROGRESS);
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement()) {
            statement.executeUpdate("""
                CREATE TRIGGER reject_test_resolution BEFORE INSERT ON complaint_events
                WHEN NEW.repair_note = 'Reject this note'
                BEGIN SELECT RAISE(ABORT, 'simulated event failure'); END
                """);
        }
        String resolution = "Replaced and tested the heater.";
        expectSaveFailure("Database resolution write error",
            () -> migrated.resolve(technician, saved.getId(), resolution, "Reject this note", List.of(source)));
        require(migrated.get(student, saved.getId()).getStatus() == Status.IN_PROGRESS
            && repairs(migrated, saved.getId()).isEmpty() && managedFiles(managed) == 1,
            "SQLite must roll back resolution status when the event insert fails and remove new photos");
        migrated.resolve(technician, saved.getId(), resolution, "Tested the replacement.", List.of(source));
        ComplaintService reopened = repairService(new SqliteTicketRepository(database),
            new SqliteTicketEventRepository(database), managed);
        var attachment = saved.getAttachments().get(0);
        require(reopened.get(technician, saved.getId()).getAttachments().equals(saved.getAttachments())
            && reopened.attachmentImage(technician, saved.getId(), attachment.id()).isPresent(),
            "SQLite must persist photo metadata and bytes across a reload and assignment");
        var repair = repairs(reopened, saved.getId()).get(0);
        require("Tested the replacement.".equals(repair.getRepairNote())
            && repair.getRepairPhotographs().get(0).evidenceType() == EvidenceType.AFTER
            && reopened.attachmentImage(student, saved.getId(), repair.getRepairPhotographs().get(0).id()).isPresent(),
            "SQLite must persist resolution evidence and its note across a reload");
        System.out.println("PASS: SQLite legacy migration, creation/repair rollback and photo reload");
    }

    private ComplaintService repairService(TicketRepository tickets, TicketEventRepository events, Path managed) {
        return new ComplaintService(tickets, events, users, new WeightedPriorityScorer(), clock(), managed);
    }

    private ComplaintService service(TicketRepository repository, Path managed) {
        return new ComplaintService(repository, new InMemoryTicketEventRepository(), users,
            new WeightedPriorityScorer(), clock(), managed);
    }

    private static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-02T08:00:00Z"), ZoneOffset.UTC);
    }

    private static Complaint create(ComplaintService service, User student, List<Path> sources) {
        return service.create(student, "Water heater damage", "The casing has cracked where the pipe connects.",
            "Residence Hall A", Category.PLUMBING, Severity.HIGH, sources);
    }

    private static void expectValidation(String message, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected validation failure containing " + message);
        } catch (ValidationException expected) {
            require(expected.getMessage().contains(message), "Unexpected photo validation error: " + expected.getMessage());
        }
    }

    private static void expectSaveFailure(String message, Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected save failure containing " + message);
        } catch (IllegalStateException expected) {
            require(expected.getMessage().contains(message), "Unexpected save error: " + expected.getMessage());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
