package com.campusfix.ui;

import com.campusfix.model.Complaint;
import com.campusfix.model.Severity;
import com.campusfix.service.SlaAssessment;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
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
import javax.swing.table.DefaultTableCellRenderer;

/** A read-only complaint table. The frame loads each row before handing it to Swing. */
public final class ComplaintTablePanel extends JPanel {
    // Year first keeps Swing's standard string sort in chronological order.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] COLUMNS = {"ID", "Title", "Category", "Priority", "Status", "Technician", "Deadline"};
    private static final int PRIORITY_COLUMN = 3;
    private static final int STATUS_COLUMN = 4;
    private static final int DEADLINE_COLUMN = 6;
    private List<Row> rows = List.of();
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return COLUMNS.length; }
        @Override public String getColumnName(int column) { return COLUMNS[column]; }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? Integer.class : column == PRIORITY_COLUMN ? Severity.class : String.class;
        }

        @Override
        public Object getValueAt(int index, int column) {
            Row row = rows.get(index);
            Complaint ticket = row.complaint();
            return switch (column) {
                case 0 -> ticket.getId();
                case 1 -> ticket.getTitle();
                case 2 -> ticket.getCategory().name();
                case PRIORITY_COLUMN -> ticket.getSeverity();
                case STATUS_COLUMN -> ticket.getStatus().name();
                case 5 -> row.technician();
                case DEADLINE_COLUMN -> deadlineText(row.deadline());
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
        int[] widths = {50, 200, 95, 80, 105, 115, 205};
        for (int index = 0; index < widths.length; index++) {
            table.getColumnModel().getColumn(index).setPreferredWidth(widths[index]);
        }
        var renderer = new ComplaintCellRenderer();
        setIndicatorColumn(PRIORITY_COLUMN, renderer, "CRITICAL");
        setIndicatorColumn(STATUS_COLUMN, renderer, "IN_PROGRESS");
        setIndicatorColumn(DEADLINE_COLUMN, renderer, "2000-00-00 00:00 (due soon)");
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
    }

    private void setIndicatorColumn(int index, DefaultTableCellRenderer renderer, String sample) {
        var column = table.getColumnModel().getColumn(index);
        FontMetrics metrics = table.getFontMetrics(table.getFont());
        column.setMinWidth(metrics.stringWidth(sample) + 8);
        column.setCellRenderer(renderer);
    }

    private static String deadlineText(SlaAssessment deadline) {
        String label = switch (deadline.status()) {
            case ON_TRACK -> "on track";
            case DUE_SOON -> "due soon";
            case OVERDUE -> "overdue";
            case RESOLVED_MET -> "met";
            case RESOLVED_BREACHED -> "late";
            case RESOLVED_UNKNOWN -> "unknown";
        };
        return DATE.format(deadline.deadline()) + " (" + label + ")";
    }

    private final class ComplaintCellRenderer extends DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                               boolean focused, int row, int column) {
            // Swing reuses this label across rows and columns, including selected cells.
            setForeground(null);
            setBackground(null);
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            Row ticket = rows.get(table.convertRowIndexToModel(row));
            int modelColumn = table.convertColumnIndexToModel(column);
            setToolTipText(modelColumn == DEADLINE_COLUMN ? ticket.deadline().displayText() : null);
            if (!selected) {
                UiColors colors = switch (modelColumn) {
                    case PRIORITY_COLUMN -> UiColors.priority(ticket.complaint().getSeverity());
                    case STATUS_COLUMN -> UiColors.status(ticket.complaint().getStatus());
                    case DEADLINE_COLUMN -> UiColors.deadline(ticket.deadline().status());
                    default -> throw new IllegalArgumentException("Unsupported indicator column: " + modelColumn);
                };
                colors.apply(this);
            }
            return this;
        }
    }

    void action(String label, UiColors colors, Consumer<Complaint> onClick) {
        JButton button = colors.button(label);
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
