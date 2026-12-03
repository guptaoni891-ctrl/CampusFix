package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.MUTED;

import com.campusfix.model.Complaint;
import com.campusfix.model.ComplaintAttachment;
import com.campusfix.model.ComplaintAttachment.EvidenceType;
import com.campusfix.model.Role;
import com.campusfix.model.Status;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import com.campusfix.service.ComplaintService.ResolutionReview;
import com.campusfix.service.UserDirectory;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.image.BufferedImage;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/** Displays complaint history, evidence, and available actions. */
final class ComplaintDetailDialog {
    private ComplaintDetailDialog() {}

    static Action show(JFrame owner, Details details, Role role, UserDirectory users) {
        Complaint ticket = details.complaint();
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel indicators = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 0));
        indicators.add(UiColors.priority(ticket.getSeverity()).label("Priority: " + ticket.getSeverity()));
        indicators.add(UiColors.status(ticket.getStatus()).label("Status: " + ticket.getStatus()
            + (details.review().reopened() ? " (Reopened)" : "")));
        var deadline = details.review().sla();
        JLabel deadlineLabel = UiColors.deadline(deadline.status()).label("Deadline: "
            + date.format(deadline.deadline()) + " (" + deadline.status().name().replace('_', ' ') + ")");
        Dimension deadlineSize = deadlineLabel.getPreferredSize();
        deadlineLabel.setPreferredSize(new Dimension(deadlineSize.width + 8, deadlineSize.height));
        deadlineLabel.setToolTipText(deadline.displayText());
        indicators.add(deadlineLabel);
        JPanel overview = new JPanel(new BorderLayout(0, 8));
        JTextArea title = textArea(ticket.getTitle(), 0);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 18f));
        title.setBorder(null);
        title.setFocusable(false);
        title.setOpaque(false);
        overview.add(title, BorderLayout.NORTH);
        String metadata = "Location: " + ticket.getLocation() + "     Category: " + ticket.getCategory()
            + "\nAssigned technician: " + details.technician();
        JTextArea info = textArea(metadata, 0);
        info.setBorder(null);
        info.setFocusable(false);
        info.setOpaque(false);
        overview.add(info, BorderLayout.CENTER);
        overview.add(indicators, BorderLayout.SOUTH);
        JPanel summary = new JPanel(new BorderLayout(0, 8));
        summary.add(overview, BorderLayout.NORTH);
        summary.add(section("Description", UiColors.scroll(textArea(ticket.getDescription(), 4))),
            BorderLayout.CENTER);
        summary.add(evidence(details, date), BorderLayout.SOUTH);
        panel.add(summary, BorderLayout.NORTH);

        panel.add(section("Activity timeline", ComplaintTimeline.create(details.history(),
            ticket.getAttachments().size(), role, users)), BorderLayout.CENTER);
        var content = new JScrollPane(panel);
        content.setBorder(null);
        content.getVerticalScrollBar().setUnitIncrement(18);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        var screen = owner.getGraphicsConfiguration().getBounds();
        var insets = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(owner.getGraphicsConfiguration());
        Dimension preferred = content.getPreferredSize();
        content.setPreferredSize(new Dimension(Math.min(preferred.width + 16, screen.width - insets.left - insets.right - 80),
            Math.min(preferred.height + 4, screen.height - insets.top - insets.bottom - 120)));

        boolean canAddNote = role != Role.TECHNICIAN || ticket.getStatus() != Status.RESOLVED;
        String action = role == Role.TECHNICIAN ? "Add progress note" : "Add comment";
        String dialogTitle = "Complaint #" + ticket.getId();
        if (role == Role.STUDENT && ticket.getStatus() == Status.RESOLVED) {
            return reviewActions(owner, content, dialogTitle, details.review().canConfirm());
        }
        if (!canAddNote) {
            JOptionPane.showOptionDialog(owner, content, dialogTitle, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[] {"Close"}, "Close");
            return null;
        }
        if (!UiColors.PRIMARY.confirm(owner, content, dialogTitle, action, "Close", null)) return null;
        return prompt(owner, ActionType.NOTE, action, action, "Save");
    }

    private static Action reviewActions(JFrame owner, Component content, String title, boolean canConfirm) {
        JButton close = UiColors.GREY.button("Close");
        JButton comment = UiColors.GREY.button("Add comment");
        JButton reopen = UiColors.AMBER.button("Reopen Complaint");
        JButton confirm = UiColors.PRIMARY.button("Confirm Resolution");
        Object[] options = canConfirm ? new Object[] {close, comment, reopen, confirm}
            : new Object[] {close, comment, reopen};
        var pane = new JOptionPane(content, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null, options, close);
        for (Object option : options) {
            JButton button = (JButton) option;
            button.addActionListener(event -> pane.setValue(button));
        }
        var dialog = pane.createDialog(owner, title);
        dialog.setResizable(true);
        try {
            dialog.getRootPane().setDefaultButton(close);
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
        }
        if (pane.getValue() == confirm) return promptFeedback(owner);
        if (pane.getValue() == reopen) {
            return prompt(owner, ActionType.REOPEN, "Reopening returns this complaint to the active queue. Give a reason.",
                "Reopen Complaint", "Reopen Complaint");
        }
        if (pane.getValue() == comment) return prompt(owner, ActionType.NOTE, "Add comment", "Add comment", "Save");
        return null;
    }

    private static Action promptFeedback(JFrame owner) {
        var ratings = new JComboBox<>(new Integer[] {1, 2, 3, 4, 5});
        ratings.setSelectedIndex(-1);
        JLabel ratingLabel = new JLabel("Rating (1–5)");
        ratingLabel.setLabelFor(ratings);
        JTextArea comment = new JTextArea(3, 32);
        comment.setLineWrap(true);
        comment.setWrapStyleWord(true);
        UiColors.formTraversal(comment);
        JLabel commentLabel = new JLabel("Comment (optional)");
        commentLabel.setLabelFor(comment);
        Object[] content = {ratingLabel, ratings, commentLabel, UiColors.scroll(comment)};
        if (!UiColors.PRIMARY.confirm(owner, content, "Resolution feedback", "Confirm Resolution", "Cancel", ratings)) {
            return null;
        }
        return new Action(ActionType.CONFIRM, comment.getText(), ratings.getSelectedIndex() + 1);
    }

    private static Action prompt(JFrame owner, ActionType type, String message, String title, String save) {
        UiColors color = type == ActionType.REOPEN ? UiColors.AMBER : UiColors.PRIMARY;
        String note = color.prompt(owner, message, title, save);
        return note == null ? null : new Action(type, note, 0);
    }

    private static JPanel evidence(Details details, DateTimeFormatter date) {
        JPanel evidence = new JPanel();
        evidence.setLayout(new BoxLayout(evidence, BoxLayout.Y_AXIS));
        var originals = details.photographs().stream()
            .filter(photo -> photo.attachment().evidenceType() == EvidenceType.BEFORE).toList();
        var previewById = details.photographs().stream()
            .collect(Collectors.toMap(photo -> photo.attachment().id(), Function.identity()));
        JPanel originalSection = section("Original Complaint Evidence (Before repair)", photographs(originals));
        originalSection.setAlignmentX(Component.LEFT_ALIGNMENT);
        evidence.add(originalSection);
        evidence.add(Box.createVerticalStrut(8));
        JLabel repairHeading = UiColors.heading("Repair Evidence (After repair)", 14);
        repairHeading.setAlignmentX(Component.LEFT_ALIGNMENT);
        evidence.add(repairHeading);
        var resolutions = details.history().stream()
            .filter(event -> event.getEventType() == TicketEventType.TICKET_RESOLVED).toList();
        if (resolutions.isEmpty()) {
            JLabel empty = new JLabel("No recorded repairs");
            MUTED.foreground(empty);
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.setMaximumSize(new Dimension(Integer.MAX_VALUE, empty.getPreferredSize().height));
            evidence.add(empty);
        }
        for (TicketEvent event : resolutions) {
            JPanel repair = new JPanel(new BorderLayout(0, 4));
            repair.setAlignmentX(Component.LEFT_ALIGNMENT);
            repair.add(new JLabel("Completed " + date.format(event.getTimestamp())), BorderLayout.NORTH);
            if (event.getRepairNote() != null) {
                JTextArea note = textArea("Repair note: " + event.getRepairNote(), 2);
                repair.add(UiColors.scroll(note), BorderLayout.CENTER);
            }
            var photos = event.getRepairPhotographs().stream()
                .map(photo -> previewById.get(photo.id())).toList();
            repair.add(photographs(photos), BorderLayout.SOUTH);
            evidence.add(repair);
        }
        return evidence;
    }

    private static Component photographs(List<Photograph> photos) {
        if (photos.isEmpty()) {
            JLabel empty = new JLabel("No photographs attached");
            MUTED.foreground(empty);
            return empty;
        }

        JPanel previews = new JPanel(new GridLayout(1, 0, 8, 0));
        var gallery = photos.stream().map(Photograph::preview).toList();
        for (int index = 0; index < photos.size(); index++) {
            int start = index;
            Photograph photo = photos.get(index);
            String name = photo.attachment().originalFilename();
            JPanel item = new JPanel();
            item.setLayout(new BoxLayout(item, BoxLayout.Y_AXIS));
            var button = UiColors.GREY.button(photo.image() == null ? "Unavailable" : "");
            if (photo.image() == null) {
                button.setToolTipText("Photograph unavailable: " + name);
            } else {
                button.setIcon(ImagePreviewDialog.scaledIcon(photo.image(), 112, 72));
                button.setToolTipText("Preview " + name);
            }
            button.setPreferredSize(new Dimension(128, 82));
            button.getAccessibleContext().setAccessibleName("Preview " + name);
            button.addActionListener(event -> ImagePreviewDialog.show(button, gallery, start));
            item.add(button);
            item.add(ImagePreviewDialog.filenameLabel(name, 160));
            var size = new JLabel(ImagePreviewDialog.fileSize(photo.attachment().sizeBytes()));
            MUTED.foreground(size);
            item.add(size);
            previews.add(item);
        }
        return previews;
    }

    static void showEvidence(Component owner, Details details) {
        ImagePreviewDialog.show(owner, details.photographs().stream().map(Photograph::preview).toList(), 0);
    }

    private static JPanel section(String name, Component content) {
        JPanel section = new JPanel(new BorderLayout(0, 4));
        section.add(UiColors.heading(name, 14), BorderLayout.NORTH);
        section.add(content, BorderLayout.CENTER);
        return section;
    }

    private static JTextArea textArea(String text, int rows) {
        JTextArea area = new JTextArea(text, rows, 50);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        return area;
    }

    enum ActionType { NOTE, CONFIRM, REOPEN }

    record Action(ActionType type, String text, int rating) {}

    record Details(Complaint complaint, String technician, ResolutionReview review, List<TicketEvent> history,
                   List<Photograph> photographs) {}

    record Photograph(ComplaintAttachment attachment, BufferedImage image) {
        ImagePreviewDialog.Photo preview() {
            return new ImagePreviewDialog.Photo(attachment.originalFilename(), image,
                attachment.evidenceType() == EvidenceType.BEFORE ? "Before repair" : "After repair");
        }
    }
}
