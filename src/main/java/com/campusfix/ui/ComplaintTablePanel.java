package com.campusfix.ui;

import com.campusfix.model.Complaint;
import com.campusfix.service.SlaAssessment;
import com.campusfix.service.SlaStatus;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;

/** A read-only complaint table. The frame loads each row before handing it to Swing. */
public final class ComplaintTablePanel extends JPanel {
    // Year first keeps Swing's standard string sort in chronological order.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] COLUMNS = {"ID", "Title", "Category", "Priority", "Status", "Technician", "Deadline"};
    private List<Row> rows = List.of();
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int column) { return COLUMNS[column]; }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Integer.class : column == 3 ? com.campusfix.model.Severity.class : String.class;
        }

        @Override
        public Object getValueAt(int index, int column) {
            Row row = rows.get(index);
            Complaint ticket = row.complaint();
            return switch (column) {
                case 0 -> ticket.getId();
                case 1 -> ticket.getTitle();
                case 2 -> ticket.getCategory().name();
                case 3 -> ticket.getSeverity();
                case 4 -> ticket.getStatus().name();
                case 5 -> row.technician();
                case 6 -> DATE.format(row.deadline().deadline())
                    + (row.deadline().status() == SlaStatus.OVERDUE ? " (overdue)" : "");
                default -> throw new IndexOutOfBoundsException(column);
            };
        }
    };
    private final JTable table = new JTable(model);
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));

    public ComplaintTablePanel() {
        super(new BorderLayout(0, 6));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        table.setRowHeight(24);
        int[] widths = {50, 230, 95, 75, 105, 120, 205};
        for (int index = 0; index < widths.length; index++) {
            table.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
        }
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
    }

    void action(String label, Consumer<Complaint> onClick) {
        JButton button = new JButton(label);
        button.setEnabled(false);
        table.getSelectionModel().addListSelectionListener(event -> button.setEnabled(table.getSelectedRow() >= 0));
        button.addActionListener(event -> {
            int row = table.getSelectedRow();
            if (row >= 0) onClick.accept(rows.get(table.convertRowIndexToModel(row)).complaint());
        });
        buttons.add(button);
    }

    void showRows(List<Row> values) {
        table.clearSelection();
        rows = List.copyOf(values);
        model.fireTableDataChanged();
    }

    List<Integer> visibleIds() {
        List<Integer> ids = new ArrayList<>();
        for (int row = 0; row < table.getRowCount(); row++) {
            ids.add(rows.get(table.convertRowIndexToModel(row)).complaint().getId());
        }
        return ids;
    }

    record Row(Complaint complaint, String technician, SlaAssessment deadline) {}
}
