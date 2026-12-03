package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.MUTED;
import static com.campusfix.ui.ThemeManager.Tone.PAPER;

import com.campusfix.model.Complaint;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.service.ComplaintFilter;
import com.campusfix.service.ComplaintQueryService;
import com.campusfix.service.SlaAssessment;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.JToolTip;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.TableColumn;
import javax.swing.table.TableRowSorter;

/** A read-only complaint table. The frame loads each row before handing it to Swing. */
public final class ComplaintTablePanel extends JPanel {
    // Year first keeps Swing's standard string sort in chronological order.
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String[] COLUMNS = {"ID", "Title", "Category", "Priority", "Status", "Technician", "Deadline",
        "Location"};
    private static final int PRIORITY_COLUMN = 3;
    private static final int STATUS_COLUMN = 4;
    private static final int DEADLINE_COLUMN = 6;
    private List<Row> sourceRows = List.of();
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
                case STATUS_COLUMN -> row.reopened() ? ticket.getStatus().name() + " (Reopened)"
                    : ticket.getStatus().name();
                case 5 -> row.technician();
                case DEADLINE_COLUMN -> deadlineText(row.deadline());
                case 7 -> ticket.getLocation();
                default -> throw new IndexOutOfBoundsException(column);
            };
        }
    };
    private final JTable table = new JTable(model) {
        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() != null && getParent().getWidth() >= getMinimumSize().width;
        }

        @Override
        public JToolTip createToolTip() {
            JToolTip tooltip = super.createToolTip();
            tooltip.putClientProperty("html.disable", Boolean.TRUE);
            return tooltip;
        }
    };
    private final TableRowSorter<AbstractTableModel> sorter = new TableRowSorter<>(model);
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 4, 0));
    private final JPanel utilities = new JPanel(new FlowLayout(FlowLayout.TRAILING, 4, 0));
    private final JLabel heading = UiColors.heading("", 18);
    private final JPanel title = new JPanel(new BorderLayout(8, 0));
    private final JLabel count = new JLabel();
    private final JLabel emptyMessage = new JLabel();
    private final CardLayout tableLayout = new CardLayout();
    private final JPanel tableContent = new JPanel(tableLayout);
    private final JTextField search = new JTextField(17);
    private final JComboBox<String> statusFilter = new JComboBox<>();
    private final JButton clear = UiColors.GREY.button("Clear filters");
    private final List<RowAction> actions = new ArrayList<>();
    private final Timer searchDelay = new Timer(150, event -> applyFilters());
    private SwingWorker<Set<Integer>, Void> pendingFilter;
    private JButton exportButton;
    private String unfilteredEmpty;

    public ComplaintTablePanel() {
        this(false);
    }

    ComplaintTablePanel(boolean filterByStatus) {
        super(new BorderLayout(0, 12));
        setOpaque(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowSorter(sorter);
        UiColors.styleTable(table);
        int[] widths = {60, 200, 100, 80, 166, 116, 190, 138};
        String[] samples = {"99999", "Complaint title", "ELECTRICAL", "CRITICAL", "IN_PROGRESS (Reopened)",
            "Unassigned", "2000-00-00 00:00 (due soon)", "Workshop Room 5"};
        var renderer = new ComplaintCellRenderer();
        for (int index = 0; index < widths.length; index++) {
            TableColumn column = table.getColumnModel().getColumn(index);
            column.setPreferredWidth(widths[index]);
            column.setMinWidth(table.getFontMetrics(table.getFont()).stringWidth(samples[index]) + 18);
            column.setCellRenderer(renderer);
        }
        MUTED.foreground(count);
        title.setOpaque(false);
        title.add(heading, BorderLayout.WEST);
        title.add(count, BorderLayout.CENTER);
        add(title, BorderLayout.NORTH);
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBorder(BorderFactory.createCompoundBorder(
            UiColors.edge(0, 0, 1, 0),
            BorderFactory.createEmptyBorder(8, 8, 8, 8)));
        buttons.setOpaque(false);
        utilities.setOpaque(false);
        toolbar.add(filterControls(filterByStatus), BorderLayout.NORTH);
        JPanel commands = new JPanel(new BorderLayout());
        commands.add(buttons, BorderLayout.WEST);
        commands.add(utilities, BorderLayout.EAST);
        toolbar.add(commands, BorderLayout.SOUTH);
        JPanel sheet = new JPanel(new BorderLayout());
        sheet.setBorder(UiColors.edge(1, 1, 1, 1));
        sheet.add(toolbar, BorderLayout.NORTH);
        var scroll = UiColors.scroll(table);
        scroll.setBorder(null);
        tableContent.add(scroll, "table");
        emptyMessage.setHorizontalAlignment(SwingConstants.CENTER);
        emptyMessage.setOpaque(true);
        ThemeManager.style(emptyMessage, () -> {
            emptyMessage.setForeground(MUTED.color());
            emptyMessage.setBackground(PAPER.color());
        });
        tableContent.add(emptyMessage, "empty");
        sheet.add(tableContent, BorderLayout.CENTER);
        add(sheet, BorderLayout.CENTER);
        installPopup();
    }

    void title(String title, String whenEmpty) {
        heading.setText(title);
        unfilteredEmpty = whenEmpty;
        emptyMessage.setText(whenEmpty);
        table.getAccessibleContext().setAccessibleName(title);
        table.getAccessibleContext().setAccessibleDescription(
            "Press Enter for details or Shift+F10 for actions on the selected complaint.");
    }

    void utility(JButton button) {
        utilities.add(button);
    }

    void exportButton(JButton button) {
        exportButton = button;
        utility(button);
    }

    private JPanel filterControls(boolean filterByStatus) {
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        controls.setBorder(BorderFactory.createEmptyBorder(0, 0, 7, 0));
        JLabel searchLabel = new JLabel("Search");
        searchLabel.setLabelFor(search);
        search.setToolTipText("Search ID, title, category, or location (Ctrl+F)");
        controls.add(searchLabel);
        controls.add(search);
        statusFilter.addItem("All statuses");
        if (filterByStatus) {
            for (Status status : Status.values()) statusFilter.addItem(status.name());
            statusFilter.getAccessibleContext().setAccessibleName("Filter by status");
            statusFilter.addActionListener(event -> filterChanged());
            controls.add(statusFilter);
        }
        searchDelay.setRepeats(false);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { filterChanged(); }
            @Override public void removeUpdate(DocumentEvent event) { filterChanged(); }
            @Override public void changedUpdate(DocumentEvent event) { filterChanged(); }
        });
        clear.setEnabled(false);
        clear.addActionListener(event -> {
            search.setText("");
            statusFilter.setSelectedIndex(0);
            applyFilters();
            focusSearch();
        });
        controls.add(clear);
        return controls;
    }

    void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    private ComplaintFilter currentFilter() {
        Status status = statusFilter.getSelectedIndex() == 0 ? null : Status.valueOf((String) statusFilter.getSelectedItem());
        return new ComplaintFilter(status, null, null, null, null, null, null, search.getText());
    }

    private void filterChanged() {
        clear.setEnabled(!currentFilter().isEmpty());
        cancelFilter();
        if (exportButton != null) exportButton.setEnabled(false);
        searchDelay.restart();
    }

    private void cancelFilter() {
        searchDelay.stop();
        if (pendingFilter != null) {
            pendingFilter.cancel(true);
            pendingFilter = null;
        }
    }

    private void applyFilters() {
        cancelFilter();
        ComplaintFilter filter = currentFilter();
        List<Row> snapshot = sourceRows;
        if (filter.isEmpty()) {
            displayRows(snapshot, null);
            return;
        }
        if (exportButton != null) exportButton.setEnabled(false);
        pendingFilter = new SwingWorker<>() {
            @Override
            protected Set<Integer> doInBackground() {
                return ComplaintQueryService.matchingQueueIds(snapshot.stream().map(Row::complaint).toList(),
                    filter.status(), filter.searchText());
            }

            @Override
            protected void done() {
                if (pendingFilter != this || isCancelled()) return;
                pendingFilter = null;
                try {
                    displayRows(snapshot, get());
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    count.setText("Search interrupted. Try again.");
                } catch (ExecutionException error) {
                    count.setText("Search unavailable. Try again.");
                }
            }
        };
        pendingFilter.execute();
    }

    @Override
    public void removeNotify() {
        cancelFilter();
        super.removeNotify();
    }

    void enableMultipleSelection() {
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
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

    private final class ComplaintCellRenderer extends UiColors.TableCell {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            Row ticket = rows.get(table.convertRowIndexToModel(row));
            int modelColumn = table.convertColumnIndexToModel(column);
            if (modelColumn == DEADLINE_COLUMN) setToolTipText(ticket.deadline().displayText());
            if (!selected) {
                UiColors colors = switch (modelColumn) {
                    case PRIORITY_COLUMN -> UiColors.priority(ticket.complaint().getSeverity());
                    case STATUS_COLUMN -> UiColors.status(ticket.complaint().getStatus());
                    case DEADLINE_COLUMN -> UiColors.deadline(ticket.deadline().status());
                    default -> null;
                };
                if (colors != null) {
                    setForeground(colors.foreground());
                    if (colors != UiColors.GREY) setBackground(colors.background());
                }
            }
            return this;
        }
    }

    void details(Consumer<Complaint> open) {
        action("View details", UiColors.GREY, row -> true, row -> "View details", open)
            .setToolTipText("View the selected complaint (Enter in the table)");
        UiColors.bindKey(table, JTable.WHEN_FOCUSED, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "details", () -> {
            Row row = singleSelection();
            if (row != null) open.accept(row.complaint());
        });
        contextAction("Copy complaint ID", row -> true, ticket -> {
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(Integer.toString(ticket.getId())), null);
            } catch (IllegalStateException | SecurityException error) {
                UiColors.AMBER.message(this, "Clipboard unavailable. Try copying the ID again.", "Copy complaint ID",
                    javax.swing.JOptionPane.WARNING_MESSAGE);
            }
        });
    }

    JButton action(String label, UiColors colors, Predicate<Row> available, Function<Row, String> buttonLabel,
                   Consumer<Complaint> onClick) {
        RowAction action = contextAction(label, available, onClick);
        JButton button = colors.button(label);
        Runnable update = () -> {
            Row selected = singleSelection();
            button.setEnabled(selected != null && available.test(selected));
            button.setText(selected == null ? label : buttonLabel.apply(selected));
        };
        update.run();
        table.getSelectionModel().addListSelectionListener(event -> update.run());
        button.addActionListener(event -> action.invoke(singleSelection()));
        buttons.add(button);
        return button;
    }

    private void installPopup() {
        table.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) { showPopup(event); }
            @Override public void mouseReleased(MouseEvent event) { showPopup(event); }
        });
        UiColors.bindKey(table, JTable.WHEN_FOCUSED, KeyStroke.getKeyStroke("shift F10"), "rowMenu", () -> {
            int selected = table.getSelectedRow();
            if (selected < 0) return;
            var cell = table.getCellRect(selected, 0, true);
            popupAt(selected, Math.max(cell.x, table.getVisibleRect().x), cell.y + cell.height);
        });
    }

    private void showPopup(MouseEvent event) {
        if (event.isPopupTrigger()) popupAt(table.rowAtPoint(event.getPoint()), event.getX(), event.getY());
    }

    private void popupAt(int viewRow, int x, int y) {
        if (viewRow < 0 || viewRow >= table.getRowCount()) return;
        table.setRowSelectionInterval(viewRow, viewRow);
        table.requestFocusInWindow();
        Row row = rowAt(viewRow);
        JPopupMenu popup = new JPopupMenu();
        for (RowAction action : actions) {
            if (!action.available().test(row)) continue;
            JMenuItem item = new JMenuItem(action.label());
            item.addActionListener(event -> action.invoke(row));
            popup.add(item);
        }
        if (popup.getComponentCount() > 0) popup.show(table, x, y);
    }

    void evidence(Consumer<Complaint> show) {
        contextAction("View evidence", Row::hasEvidence, show);
    }

    private RowAction contextAction(String label, Predicate<Row> available, Consumer<Complaint> onClick) {
        var action = new RowAction(label, available, onClick);
        actions.add(action);
        return action;
    }

    private Row singleSelection() {
        return table.getSelectedRowCount() == 1 ? rowAt(table.getSelectedRow()) : null;
    }

    private Row rowAt(int viewRow) {
        return rows.get(table.convertRowIndexToModel(viewRow));
    }

    void showRows(List<Row> values) {
        sourceRows = List.copyOf(values);
        applyFilters();
    }

    private void displayRows(List<Row> values, Set<Integer> matches) {
        ListSelectionModel selection = table.getSelectionModel();
        Set<Integer> selected = Set.copyOf(selectedIds());
        selection.setValueIsAdjusting(true);
        table.clearSelection();
        if (rows != values) {
            rows = values;
            model.fireTableDataChanged();
        }
        sorter.setRowFilter(matches == null ? null : new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends AbstractTableModel, ? extends Integer> entry) {
                return matches.contains(entry.getValue(0));
            }
        });
        if (!selected.isEmpty()) {
            for (int viewRow = 0; viewRow < table.getRowCount(); viewRow++) {
                if (selected.contains(rowAt(viewRow).complaint().getId())) {
                    table.addRowSelectionInterval(viewRow, viewRow);
                }
            }
        }
        selection.setValueIsAdjusting(false);
        int visible = table.getRowCount();
        if (exportButton != null) exportButton.setEnabled(true);
        count.setText(visible + (visible == 1 ? " complaint shown" : " complaints shown"));
        emptyMessage.setText(matches == null ? unfilteredEmpty : "No complaints match these filters.");
        if (visible == 0 && table.hasFocus()) search.requestFocusInWindow();
        tableLayout.show(tableContent, visible == 0 ? "empty" : "table");
    }

    List<Integer> visibleIds() {
        List<Integer> ids = new ArrayList<>();
        for (int row = 0; row < table.getRowCount(); row++) {
            ids.add(rowAt(row).complaint().getId());
        }
        return ids;
    }

    List<Integer> selectedIds() {
        List<Integer> ids = new ArrayList<>();
        for (int row : table.getSelectedRows()) {
            ids.add(rowAt(row).complaint().getId());
        }
        return ids;
    }

    record Row(Complaint complaint, String technician, SlaAssessment deadline, boolean reopened, boolean hasEvidence) {}

    private record RowAction(String label, Predicate<Row> available, Consumer<Complaint> handler) {
        void invoke(Row row) {
            if (row != null && available.test(row)) handler.accept(row.complaint());
        }
    }
}
