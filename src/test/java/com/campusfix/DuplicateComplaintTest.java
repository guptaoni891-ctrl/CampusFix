package com.campusfix;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.User;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.DuplicateComplaintDetector;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import com.campusfix.service.WeightedPriorityScorer;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import javax.imageio.ImageIO;

final class DuplicateComplaintTest {
    private static final String TITLE = "Ceiling light failed";
    private static final String DESCRIPTION = "Ceiling light flickers above north desk";
    private static final String LOCATION = "Library, room 201";
    private static final Category CATEGORY = Category.ELECTRICAL;
    private static final Severity SEVERITY = Severity.HIGH;
    private static final Clock CLOCK = Clock.fixed(Instant.EPOCH, ZoneOffset.UTC);

    static void run() throws Exception {
        Path directory = Files.createTempDirectory("campusfix-duplicates-");
        try {
            exercise(directory);
        } finally {
            try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void exercise(Path directory) throws Exception {
        Path tickets = directory.resolve("complaints.tsv");
        Path history = directory.resolve("events.tsv");
        Path attachments = directory.resolve("attachments");
        var repository = new FileTicketRepository(tickets);
        var events = new FileTicketEventRepository(history);
        var users = new UserDirectory();
        var scorer = new WeightedPriorityScorer();
        var service = new ComplaintService(repository, events, users, scorer, CLOCK, attachments);
        User owner = users.login("student", "demo123");
        User other = users.login("student2", "demo123");
        User admin = users.login("admin", "demo123");
        Complaint original = service.create(owner, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY);
        int id = original.getId();

        var ownWarning = service.submit(owner, " CEILING light failed! ", DESCRIPTION + " desk",
            "  library   room-201 ", CATEGORY, SEVERITY, List.of()).orElseThrow();
        require(ownWarning.equals(new ComplaintService.DuplicateWarning(Status.OPEN, id, LOCATION, CATEGORY)),
            "Normalized identical wording must show authorized match details");
        expectValidation(() -> service.submit(admin, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of()));
        expectValidation(() -> service.get(other, id));

        Path photo = directory.resolve("light.png");
        require(ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", photo.toFile()),
            "Write PNG test fixture");
        byte[] beforeTickets = Files.readAllBytes(tickets);
        byte[] beforeHistory = Files.readAllBytes(history);
        String similarTitle = "Flickering ceiling light";
        String similarDescription = "Ceiling light flickers above north study desk";
        var privateWarning = service.submit(other, similarTitle, similarDescription, LOCATION, CATEGORY,
            SEVERITY, List.of(photo)).orElseThrow();
        require(privateWarning.equals(new ComplaintService.DuplicateWarning(Status.OPEN, null, null, null)),
            "A similar complaint by another student must disclose only status");
        require(Arrays.equals(beforeTickets, Files.readAllBytes(tickets))
            && Arrays.equals(beforeHistory, Files.readAllBytes(history))
            && Files.notExists(attachments) && Files.exists(photo), "Cancelling must leave all stores untouched");

        var strict = new ComplaintService(repository, events, users, scorer, CLOCK, attachments,
            new DuplicateComplaintDetector(0.70));
        require(strict.submit(other, similarTitle, similarDescription, LOCATION, CATEGORY, SEVERITY, List.of()).isEmpty(),
            "A 6/9 overlap must fall below the configured 0.70 threshold");
        require(new FileTicketRepository(tickets).findAll().size() == 2,
            "Unmatched submission must be readable after reopening the repository");

        var technician = users.technicians().get(0);
        service.assign(admin, id, technician);
        require(service.submit(owner, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of())
            .orElseThrow().status() == Status.ASSIGNED, "Assigned complaints are active");
        service.changeStatus(technician, id, Status.IN_PROGRESS);
        require(service.submit(owner, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of())
            .orElseThrow().status() == Status.IN_PROGRESS, "In-progress complaints are active");

        Complaint continued = service.create(other, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of(photo));
        require(continued.getId() != id && continued.getStatus() == Status.OPEN
            && Files.mismatch(photo, attachments.resolve(continued.getAttachments().get(0).relativePath())) == -1,
            "Continuing must save a separate complaint and its photograph");
        require(service.submit(owner, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of())
            .orElseThrow().reference() == id, "Equal scores must prefer the lower complaint reference");
        service.assign(admin, continued.getId(), technician);
        service.changeStatus(technician, continued.getId(), Status.IN_PROGRESS);
        service.changeStatus(technician, continued.getId(), Status.RESOLVED, "Replaced and tested the light fixture.");
        service.changeStatus(technician, id, Status.RESOLVED, "Replaced and tested the light fixture.");
        // An unresolved, weaker match remains after the two identical matches are resolved.
        var remaining = service.submit(owner, TITLE, DESCRIPTION, LOCATION, CATEGORY, SEVERITY, List.of()).orElseThrow();
        require(remaining.status() == Status.OPEN && remaining.reference() == null,
            "Resolved complaints must be skipped even when their wording is identical");

        require(service.submit(owner, TITLE, DESCRIPTION, "Library room 202", CATEGORY, SEVERITY, List.of()).isEmpty(),
            "An identical complaint at another location must be accepted");
        require(service.submit(owner, TITLE, DESCRIPTION, LOCATION, Category.OTHER, SEVERITY, List.of()).isEmpty(),
            "An identical complaint in another category must be accepted");
        require(service.submit(owner, "Mains breaker stuck", "Electrical switch cannot be reset",
            LOCATION, CATEGORY, SEVERITY, List.of()).isEmpty(), "Unrelated wording must be accepted");

        LocalDateTime now = LocalDateTime.now(CLOCK);
        repository.save(new Complaint(repository.nextId(), owner.getId(), "Ceiling light failed", "",
            "Library room 301", CATEGORY, SEVERITY, now, Status.OPEN, null, now));
        require(service.submit(owner, TITLE, "Ceiling light failed", "Library room 301",
            CATEGORY, SEVERITY, List.of()).isPresent(), "A legacy empty description can still match on title keywords");
        repository.save(new Complaint(repository.nextId(), owner.getId(), ".....", "",
            "Library room 302", CATEGORY, SEVERITY, now, Status.OPEN, null, now));
        require(service.submit(owner, "!!!!!", "..........", "Library room 302", CATEGORY, SEVERITY, List.of())
            .isEmpty(), "Empty keyword sets must never match");
        System.out.println("PASS: duplicate matching, status and permissions, cancellation and continuation");
    }

    private static void expectValidation(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected validation failure");
        } catch (ValidationException expected) {
            // The normal service permission check must still apply.
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
