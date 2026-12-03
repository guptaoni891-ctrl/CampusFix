package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.MUTED;

import com.campusfix.model.Role;
import com.campusfix.model.Status;
import com.campusfix.model.TicketEvent;
import com.campusfix.service.UserDirectory;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.text.DefaultCaret;

/** Presents the activity already authorized and loaded by ComplaintService. */
final class ComplaintTimeline {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss", Locale.ENGLISH);
    private static final int ROW_PADDING = 12;

    private ComplaintTimeline() {}

    static JComponent create(List<TicketEvent> history, int originalPhotos, Role viewer, UserDirectory users) {
        if (history.isEmpty()) {
            JLabel empty = new JLabel("No activity has been recorded for this complaint.");
            MUTED.foreground(empty);
            empty.setBorder(BorderFactory.createEmptyBorder(10, ROW_PADDING, 10, ROW_PADDING));
            return empty;
        }

        JPanel rows = new JPanel(new GridBagLayout());
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridwidth = GridBagConstraints.REMAINDER;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        List<JTextArea> descriptions = new ArrayList<>();
        var newestFirst = Comparator.comparing(TicketEvent::getTimestamp).thenComparingLong(TicketEvent::getEventId)
            .reversed();
        for (TicketEvent event : history.stream().sorted(newestFirst).toList()) {
            Entry entry = describe(event, originalPhotos, users);
            JPanel header = new JPanel(new BorderLayout(0, 2));
            header.add(UiColors.heading(entry.title(), 14), BorderLayout.NORTH);
            JLabel metadata = new JLabel(DATE.format(event.getTimestamp()) + "  ·  "
                + actorLabel(event.getActorId(), viewer, users));
            MUTED.foreground(metadata);
            header.add(metadata, BorderLayout.CENTER);

            JTextArea description = new JTextArea();
            description.setEditable(false);
            description.setLineWrap(true);
            description.setWrapStyleWord(true);
            description.setOpaque(false);
            description.setBorder(BorderFactory.createEmptyBorder());
            // Populating read-only notes should leave the viewport at the newest event.
            ((DefaultCaret) description.getCaret()).setUpdatePolicy(DefaultCaret.NEVER_UPDATE);
            description.setText(entry.description());
            descriptions.add(description);

            JPanel row = new JPanel(new BorderLayout(0, 4));
            row.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(rows.getComponentCount() == 0 ? 0 : 1,
                0, 0, 0), BorderFactory.createEmptyBorder(8, ROW_PADDING, 8, ROW_PADDING)));
            row.add(header, BorderLayout.NORTH);
            row.add(description, BorderLayout.CENTER);
            rows.add(row, constraints);
        }

        JPanel view = new JPanel(new BorderLayout());
        view.add(rows, BorderLayout.NORTH);
        JScrollPane scroll = UiColors.scroll(view);
        scroll.setPreferredSize(new Dimension(680, 245));
        scroll.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getAccessibleContext().setAccessibleName("Complaint activity timeline");
        var viewport = scroll.getViewport();
        viewport.addChangeListener(change -> {
            int width = viewport.getExtentSize().width;
            if (width <= 0 || view.isPreferredSizeSet() && view.getPreferredSize().width == width) return;
            // Measure wrapped text at the viewport width before Swing lays out the rows.
            for (JTextArea description : descriptions) {
                description.setSize(Math.max(1, width - 2 * ROW_PADDING), 1);
            }
            view.setPreferredSize(new Dimension(width, rows.getPreferredSize().height));
        });
        return scroll;
    }

    private static Entry describe(TicketEvent event, int originalPhotos, UserDirectory users) {
        String note = event.getNote();
        return switch (event.getEventType()) {
            case TICKET_CREATED -> new Entry("Complaint created", "Complaint submitted."
                + (originalPhotos == 0 ? "" : "\nOriginal evidence attached: " + photographs(originalPhotos) + "."));
            case TECHNICIAN_ASSIGNED -> new Entry("Technician assigned",
                note == null ? "A technician was assigned." : "Assigned to " + userName(note, users) + ".");
            case TECHNICIAN_REASSIGNED -> {
                String[] technicians = values(note);
                yield new Entry("Technician reassigned", technicians.length == 2
                    ? "Technician: " + userName(technicians[0], users) + " → " + userName(technicians[1], users)
                    : noteOr(note, "The assigned technician changed."));
            }
            case STATUS_CHANGED -> {
                String[] statuses = values(note);
                boolean started = statuses.length == 2 && Status.IN_PROGRESS.name().equals(statuses[1]);
                yield new Entry(started ? "Repair started" : "Status changed", statuses.length == 2
                    ? "Status: " + statusLabel(statuses[0]) + " → " + statusLabel(statuses[1])
                    : noteOr(note, "The complaint status changed."));
            }
            case COMMENT_ADDED -> new Entry("Comment added", noteOr(note, "A comment was added."));
            case PROGRESS_UPDATED -> new Entry("Progress note added", noteOr(note, "A progress note was added."));
            case TICKET_RESOLVED -> {
                int repairPhotos = event.getRepairPhotographs().size();
                String description = note == null ? "The complaint was resolved." : "Resolution note: " + note;
                if (event.getRepairNote() != null) description += "\nRepair note: " + event.getRepairNote();
                if (repairPhotos > 0) description += "\nRepair evidence added: " + photographs(repairPhotos) + ".";
                yield new Entry("Complaint resolved", description);
            }
            case RESOLUTION_CONFIRMED -> new Entry("Student feedback",
                "Rating " + event.getRating() + " / 5" + (note == null ? "" : "\n" + note));
            case TICKET_REOPENED -> new Entry("Complaint reopened",
                note == null ? "The complaint was reopened." : "Reason: " + note);
        };
    }

    private static String[] values(String note) {
        return note == null ? new String[0] : note.split("\\|", -1);
    }

    private static String noteOr(String note, String fallback) {
        return note == null ? fallback : note;
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "OPEN" -> "Open";
            case "ASSIGNED" -> "Assigned";
            case "IN_PROGRESS" -> "In progress";
            case "RESOLVED" -> "Resolved";
            default -> status;
        };
    }

    private static String photographs(int count) {
        return count + (count == 1 ? " photograph" : " photographs");
    }

    private static String userName(String id, UserDirectory users) {
        var user = users.byId(id);
        return user == null ? id : user.getName();
    }

    private static String actorLabel(String id, Role viewer, UserDirectory users) {
        var user = users.byId(id);
        if (user == null) return viewer == Role.ADMIN ? "User " + id : "User";
        String role = switch (user.getRole()) {
            case STUDENT -> "Student";
            case TECHNICIAN -> "Technician";
            case ADMIN -> "Administrator";
        };
        return viewer == Role.ADMIN ? role + " · " + user.getName() : role;
    }

    private record Entry(String title, String description) {}
}
