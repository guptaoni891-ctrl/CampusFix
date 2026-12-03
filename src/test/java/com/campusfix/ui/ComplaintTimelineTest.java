package com.campusfix.ui;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Role;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.WeightedPriorityScorer;
import java.awt.Container;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;

public final class ComplaintTimelineTest {
    private ComplaintTimelineTest() {}

    public static void run(Path directory) throws Exception {
        Files.createDirectory(directory);
        Path photo = directory.resolve("evidence.png");
        ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "PNG", photo.toFile());
        UserDirectory users = new UserDirectory();
        var student = users.login("student", "demo123");
        var admin = users.login("admin", "demo123");
        var technician = users.technicians().get(0);
        var replacement = users.technicians().get(1);
        Clock submission = Clock.fixed(Instant.parse("2025-02-03T14:05:06Z"), ZoneOffset.UTC);
        Clock updates = Clock.fixed(Instant.parse("2025-02-03T15:06:07Z"), ZoneOffset.UTC);

        Path tickets = directory.resolve("complaints.tsv");
        LocalDateTime legacyDate = LocalDateTime.of(2024, 1, 9, 10, 15);
        Complaint legacy = new Complaint(1000, student.getId(), "Older complaint", "Imported complaint",
            "Workshop", Category.OTHER, Severity.LOW, legacyDate, Status.RESOLVED, null, legacyDate);
        new FileTicketRepository(tickets).save(legacy);
        ComplaintService intake = service(directory, users, submission);
        Complaint ticket = intake.create(student, "Workshop fixture failed", "The fixture in the workshop stopped working.",
            "Equipment bench", Category.ELECTRICAL, Severity.MEDIUM, List.of(photo));
        int id = ticket.getId();
        ComplaintService workflow = service(directory, users, updates);
        workflow.assign(admin, id, technician);
        workflow.changeStatus(technician, id, Status.IN_PROGRESS);
        workflow.assign(admin, id, replacement);
        String longNote = "The technician inspected the wiring and checked the main connections. ".repeat(12)
            + "\nThe next line also needs to stay visible.";
        workflow.addProgressNote(replacement, id, longNote);
        workflow.addComment(student, id, "The bench is available for testing.");
        workflow.resolve(replacement, id, "Replaced the damaged connector.", "Tested with a meter.", List.of(photo));
        long cycle = workflow.resolutionReview(workflow.get(student, id), workflow.eventsFor(student, id)).cycleId();
        workflow.confirmResolution(student, id, cycle, 4, "The fixture worked in class.");
        workflow.reopen(student, id, cycle, "The connector failed again.");

        ComplaintService reloaded = service(directory, users, updates);
        var adminHistory = reloaded.eventsFor(admin, id);
        var technicianHistory = reloaded.eventsFor(replacement, id);
        var legacyHistory = reloaded.eventsFor(student, legacy.getId());
        int originalPhotos = reloaded.get(student, id).getAttachments().size();
        SwingUtilities.invokeAndWait(() -> {
            ThemeManager.initialize(null);
            var timeline = (JScrollPane) ComplaintTimeline.create(adminHistory, originalPhotos, Role.ADMIN, users);
            var rows = rows(timeline);
            require(titles(rows).equals(List.of("Complaint reopened", "Student feedback", "Complaint resolved",
                "Comment added", "Progress note added", "Technician reassigned", "Repair started",
                "Technician assigned", "Complaint created")), "Timeline must order recorded actions newest first");
            require(metadata(rows.get(0)).equals("03 Feb 2025 15:06:07  ·  Student · Riya Sharma")
                && metadata(rows.get(8)).startsWith("03 Feb 2025 14:05:06"), "Show the event date, time, and actor");
            require(note(rows.get(0)).getText().equals("Reason: The connector failed again.")
                && note(rows.get(1)).getText().equals("Rating 4 / 5\nThe fixture worked in class.")
                && note(rows.get(2)).getText().contains("Repair note: Tested with a meter.\nRepair evidence added: 1 photograph.")
                && note(rows.get(5)).getText().equals("Technician: Samir Patel → Sara Ali")
                && note(rows.get(6)).getText().equals("Status: Assigned → In progress")
                && note(rows.get(7)).getText().equals("Assigned to Samir Patel.")
                && note(rows.get(8)).getText().contains("Original evidence attached: 1 photograph."),
                "Show recorded notes, changes, and supporting evidence");

            JTextArea longDescription = note(rows.get(4));
            layout(timeline, 660);
            int wideHeight = longDescription.getHeight();
            layout(timeline, 360);
            require(longDescription.getText().equals(longNote) && longDescription.getLineWrap()
                && longDescription.getHeight() > wideHeight
                && longDescription.getHeight() >= longDescription.getPreferredSize().height,
                "A long multiline note must expand to its full wrapped height at narrower widths");
            require(timeline.getVerticalScrollBar().isVisible() && !timeline.getHorizontalScrollBar().isVisible()
                && timeline.getViewport().getViewPosition().y == 0
                && timeline.getViewport().getViewRect().contains(0, 0), "Open at the newest event with vertical scrolling");
            timeline.getVerticalScrollBar().setValue(timeline.getVerticalScrollBar().getMaximum());
            require(rows.get(8).getVisibleRect().height == rows.get(8).getHeight(), "Scroll to the oldest event");
            require(timeline.getViewport().getView().getBackground().equals(ThemeManager.Tone.PAPER.color())
                && longDescription.getForeground().equals(ThemeManager.Tone.INK.color()), "Use the light palette");

            ThemeManager.setTheme(ThemeManager.Theme.DARK);
            try {
                var restricted = (JScrollPane) ComplaintTimeline.create(technicianHistory, originalPhotos,
                    Role.TECHNICIAN, users);
                var restrictedRows = rows(restricted);
                require(!titles(restrictedRows).contains("Student feedback")
                    && metadata(restrictedRows.get(0)).equals("03 Feb 2025 15:06:07  ·  Student")
                    && metadata(restrictedRows.get(6)).endsWith(" ·  Administrator"),
                    "Honor service visibility and show roles to non-administrators");
                require(restricted.getViewport().getView().getBackground().equals(ThemeManager.Tone.PAPER.color())
                    && note(restrictedRows.get(0)).getForeground().equals(ThemeManager.Tone.INK.color()),
                    "Use the dark palette");
                var empty = (JLabel) ComplaintTimeline.create(legacyHistory, 0, Role.STUDENT, users);
                require(empty.getText().equals("No activity has been recorded for this complaint."),
                    "An older complaint without events must have an empty timeline");
            } finally {
                ThemeManager.setTheme(ThemeManager.Theme.LIGHT);
            }
        });
        System.out.println("PASS: complaint timeline order, timestamps, recorded evidence, role visibility, wrapping, scrolling, and themes");
    }

    private static ComplaintService service(Path directory, UserDirectory users, Clock clock) {
        return new ComplaintService(new FileTicketRepository(directory.resolve("complaints.tsv")),
            new FileTicketEventRepository(directory.resolve("events.tsv")), users, new WeightedPriorityScorer(),
            clock, directory.resolve("attachments"));
    }

    private static List<JPanel> rows(JScrollPane timeline) {
        var viewportView = (JPanel) timeline.getViewport().getView();
        var entries = (JPanel) viewportView.getComponent(0);
        return Arrays.stream(entries.getComponents()).map(JPanel.class::cast).toList();
    }

    private static List<String> titles(List<JPanel> rows) {
        return rows.stream().map(row -> ((JLabel) ((JPanel) row.getComponent(0)).getComponent(0)).getText()).toList();
    }

    private static String metadata(JPanel row) {
        return ((JLabel) ((JPanel) row.getComponent(0)).getComponent(1)).getText();
    }

    private static JTextArea note(JPanel row) {
        return (JTextArea) row.getComponent(1);
    }

    private static void layout(JScrollPane timeline, int width) {
        timeline.setSize(width, 220);
        for (int pass = 0; pass < 3; pass++) layoutChildren(timeline);
    }

    private static void layoutChildren(Container container) {
        container.doLayout();
        for (var child : container.getComponents()) {
            if (child instanceof Container nested) layoutChildren(nested);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
