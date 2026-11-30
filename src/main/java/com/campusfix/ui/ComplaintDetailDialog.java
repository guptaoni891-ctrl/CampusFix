package com.campusfix.ui;

import com.campusfix.model.Complaint;
import com.campusfix.model.Role;
import com.campusfix.model.Status;
import com.campusfix.model.TicketEvent;
import com.campusfix.service.SlaAssessment;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.table.DefaultTableModel;

/** Displays the stored history and lets its reader add a comment or progress note. */
final class ComplaintDetailDialog {
    private ComplaintDetailDialog() {}

    static String show(JFrame owner, Details details, Role role) {
        Complaint ticket = details.complaint();
        DateTimeFormatter date = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        String header = ticket.getTitle() + "\nLocation: " + ticket.getLocation()
            + "    Category: " + ticket.getCategory()
            + "\n\n" + ticket.getDescription();
        JPanel indicators = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        indicators.add(UiColors.priority(ticket.getSeverity()).label("Priority: " + ticket.getSeverity()));
        indicators.add(UiColors.status(ticket.getStatus()).label("Status: " + ticket.getStatus()));
        SlaAssessment deadline = details.deadline();
        JLabel deadlineLabel = UiColors.deadline(deadline.status()).label("Deadline: "
            + date.format(deadline.deadline()) + " (" + deadline.status().name().replace('_', ' ') + ")");
        deadlineLabel.setToolTipText(deadline.displayText());
        indicators.add(deadlineLabel);
        JPanel overview = new JPanel(new BorderLayout(0, 5));
        overview.add(indicators, BorderLayout.NORTH);
        overview.add(new JScrollPane(textArea(header, 6, false)), BorderLayout.CENTER);
        panel.add(overview, BorderLayout.NORTH);

        DefaultTableModel model = new DefaultTableModel(new String[] {"Date", "Event", "Actor", "Note"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (TicketEvent event : details.history()) {
            model.addRow(new Object[] {date.format(event.getTimestamp()),
                event.getEventType().name().replace('_', ' '), event.getActorId(),
                event.getNote() == null ? "" : event.getNote()});
        }
        JTable history = new JTable(model);
        history.setFillsViewportHeight(true);
        history.setRowHeight(22);
        int[] widths = {145, 170, 60, 295};
        for (int index = 0; index < widths.length; index++) {
            history.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
        }
        JScrollPane scroll = new JScrollPane(history);
        scroll.setBorder(BorderFactory.createTitledBorder(details.history().isEmpty()
            ? "History (no events recorded)" : "History"));
        scroll.setPreferredSize(new Dimension(670, 190));
        panel.add(scroll, BorderLayout.CENTER);
        JTextArea eventNote = textArea("", 2, false);
        eventNote.setBorder(BorderFactory.createTitledBorder("Selected event note"));
        history.getSelectionModel().addListSelectionListener(event -> {
            int row = history.getSelectedRow();
            eventNote.setText(row < 0 ? "" : String.valueOf(model.getValueAt(row, 3)));
        });
        panel.add(new JScrollPane(eventNote), BorderLayout.SOUTH);

        boolean canAddNote = role != Role.TECHNICIAN || ticket.getStatus() != Status.RESOLVED;
        String action = role == Role.TECHNICIAN ? "Add progress note" : "Add comment";
        Object[] options = canAddNote ? new Object[] {"Close", action} : new Object[] {"Close"};
        String title = "Complaint #" + ticket.getId();
        int choice = JOptionPane.showOptionDialog(owner, panel, title, JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (choice != 1) return null;
        return UiColors.BLUE.prompt(owner, action, action, "Save");
    }

    private static JTextArea textArea(String text, int rows, boolean editable) {
        JTextArea area = new JTextArea(text, rows, 50);
        area.setEditable(editable);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        return area;
    }

    record Details(Complaint complaint, SlaAssessment deadline, List<TicketEvent> history) {}
}
