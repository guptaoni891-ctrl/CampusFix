package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.*;

import com.campusfix.model.Category;
import com.campusfix.model.Status;
import com.campusfix.model.User;
import com.campusfix.service.AnalyticsService;
import com.campusfix.service.AnalyticsSnapshot;
import com.campusfix.service.ReportType;
import com.campusfix.service.ReportingPeriod;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;

/** Administrator statistics for a single complaint creation-date cohort. */
final class AnalyticsPanel extends JPanel {
    private final AnalyticsService analytics;
    private final User administrator;
    private final JComboBox<ReportingPeriod> period = new JComboBox<>(ReportingPeriod.values());
    private final CardLayout reportCards = new CardLayout();
    private final JPanel report = new JPanel(reportCards);
    private final JLabel message = new JLabel("Loading statistics…", SwingConstants.CENTER);
    private final JLabel scope = new JLabel();
    private final JLabel total = new JLabel();
    private final JLabel active = new JLabel();
    private final JLabel resolved = new JLabel();
    private final JLabel overdue = new JLabel();
    private final JLabel reopened = new JLabel();
    private final JLabel duration = new JLabel();
    private final JLabel resolutionRate = new JLabel();
    private final JLabel complianceRate = new JLabel();
    private final JLabel rating = new JLabel();
    private final BarChart categories = new BarChart("Complaints by category");
    private final BarChart statuses = new BarChart("Complaints by status");
    private final JTable workload = table("Technician", "Active complaints");
    private final JTable submissions = table("Creation date", "Complaints");
    private SwingWorker<AnalyticsSnapshot, Void> pending;

    AnalyticsPanel(AnalyticsService analytics, User administrator,
                   BiConsumer<ReportType, ReportingPeriod> export) {
        super(new BorderLayout(0, 10));
        this.analytics = analytics;
        this.administrator = administrator;
        setOpaque(false);
        report.setOpaque(false);

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(UiColors.heading("Statistics", 18), BorderLayout.WEST);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        controls.setOpaque(false);
        JLabel periodLabel = new JLabel("Reporting period");
        periodLabel.setLabelFor(period);
        Dimension labelSize = periodLabel.getPreferredSize();
        periodLabel.setPreferredSize(new Dimension(labelSize.width + 6, labelSize.height));
        controls.add(periodLabel);
        controls.add(period);
        var refresh = UiColors.GREY.button("Refresh");
        refresh.setToolTipText("Refresh statistics (F5)");
        refresh.addActionListener(event -> refresh());
        controls.add(refresh);
        header.add(controls, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 10));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 8));
        JPanel summary = new JPanel(new BorderLayout(0, 7));
        summary.setOpaque(false);
        MUTED.foreground(scope);
        scope.setToolTipText("The period includes today. Status, overdue counts and workload are current.");
        summary.add(scope, BorderLayout.NORTH);
        summary.add(metricGrid(), BorderLayout.CENTER);
        content.add(summary, BorderLayout.NORTH);

        JPanel charts = new JPanel(new GridLayout(1, 2, 10, 0));
        charts.setOpaque(false);
        charts.add(section("Complaints by category", categories));
        charts.add(section("Complaints by status", statuses));
        JPanel tables = new JPanel(new GridLayout(1, 2, 10, 0));
        tables.setOpaque(false);
        tables.add(section("Technician workload", scrollTable(workload)));
        submissions.getTableHeader().setToolTipText("Calendar dates with at least one submission.");
        tables.add(section("Submissions over time", scrollTable(submissions)));
        JPanel visuals = new JPanel(new BorderLayout(0, 10));
        visuals.setOpaque(false);
        visuals.add(charts, BorderLayout.NORTH);
        visuals.add(tables, BorderLayout.CENTER);
        content.add(visuals, BorderLayout.CENTER);

        JScrollPane scroll = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        report.add(message, "message");
        report.add(scroll, "data");
        add(report, BorderLayout.CENTER);

        JPanel exports = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        exports.setOpaque(false);
        var deadlines = UiColors.GREY.button("Deadline summary CSV…");
        deadlines.addActionListener(event -> export.accept(ReportType.SLA_SUMMARY, selectedPeriod()));
        exports.add(deadlines);
        var technicians = UiColors.GREY.button("Technician summary CSV…");
        technicians.addActionListener(event -> export.accept(ReportType.TECHNICIAN_SUMMARY, selectedPeriod()));
        exports.add(technicians);
        add(exports, BorderLayout.SOUTH);
        period.addActionListener(event -> refresh());
    }

    private JPanel metricGrid() {
        JPanel grid = new JPanel(new GridLayout(1, 2, 10, 0));
        grid.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(1, 1, 1, 1),
            BorderFactory.createEmptyBorder(6, 10, 6, 10)));
        JPanel counts = new JPanel(new GridLayout(0, 1, 0, 3));
        JPanel outcomes = new JPanel(new GridLayout(0, 1, 0, 3));
        metric(counts, "Total complaints", total, "Complaints created in the selected period.");
        metric(counts, "Active", active, "Open, Assigned and In progress.");
        metric(counts, "Resolved", resolved, "Complaints currently marked Resolved.");
        metric(counts, "Overdue active", overdue, "Active complaints past their original SLA deadline.");
        metric(counts, "Reopened", reopened, "Complaints with at least one recorded reopening.");
        metric(outcomes, "Average resolution time", duration,
            "Original creation to the valid completion of the current resolved cycle.");
        metric(outcomes, "Resolution rate", resolutionRate,
            "Currently resolved complaints divided by all complaints in the period.");
        metric(outcomes, "SLA compliance rate", complianceRate,
            "On-time completions divided by completions with known SLA outcomes.");
        metric(outcomes, "Average student rating", rating,
            "Mean of all ratings submitted for complaints in the period, including earlier resolution cycles.");
        grid.add(counts);
        JPanel outcomeColumn = new JPanel(new BorderLayout());
        outcomeColumn.add(outcomes, BorderLayout.NORTH);
        grid.add(outcomeColumn);
        return grid;
    }

    private static void metric(JPanel group, String name, JLabel value, String basis) {
        JLabel label = new JLabel(name);
        label.setLabelFor(value);
        label.setToolTipText(basis);
        value.setToolTipText(basis);
        value.setHorizontalAlignment(SwingConstants.RIGHT);
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.add(label, BorderLayout.CENTER);
        row.add(value, BorderLayout.EAST);
        group.add(row);
    }

    void refresh() {
        if (pending != null) pending.cancel(true);
        ReportingPeriod selected = selectedPeriod();
        message.setText("Loading statistics…");
        message.setToolTipText(null);
        reportCards.show(report, "message");
        pending = new SwingWorker<>() {
            @Override
            protected AnalyticsSnapshot doInBackground() {
                return analytics.analyze(administrator, analytics.creationFilter(selected));
            }

            @Override
            protected void done() {
                if (pending != this || isCancelled()) return;
                pending = null;
                try {
                    display(get());
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    message.setText("Statistics refresh interrupted. Select Refresh to retry.");
                } catch (ExecutionException error) {
                    message.setText("Statistics unavailable. Select Refresh to retry.");
                }
            }
        };
        pending.execute();
    }

    private ReportingPeriod selectedPeriod() {
        return (ReportingPeriod) period.getSelectedItem();
    }

    @Override
    public void removeNotify() {
        if (pending != null) {
            pending.cancel(true);
            pending = null;
        }
        super.removeNotify();
    }

    private void display(AnalyticsSnapshot snapshot) {
        scope.setText(snapshot.filter().createdFrom() == null ? "All complaint creation dates"
            : "Complaints created " + snapshot.filter().createdFrom() + " to " + snapshot.filter().createdTo());
        total.setText(Integer.toString(snapshot.totalComplaints()));
        active.setText(Long.toString(snapshot.activeComplaints()));
        resolved.setText(Long.toString(snapshot.count(Status.RESOLVED)));
        overdue.setText(Long.toString(snapshot.overdueUnresolved()));
        reopened.setText(Long.toString(snapshot.reopenedComplaints()));
        duration.setText(snapshot.averageResolutionDuration().map(AnalyticsPanel::formatDuration).orElse("N/A"));
        resolutionRate.setText(format(snapshot.resolutionRate(), "%.1f%%"));
        complianceRate.setText(format(snapshot.slaComplianceRate(), "%.1f%%"));
        rating.setText(format(snapshot.averageFeedbackRating(), "%.1f / 5"));
        categories.showCounts(Category.values(), snapshot.categoryCounts());
        statuses.showCounts(Status.values(), snapshot.statusCounts());

        DefaultTableModel workloadRows = (DefaultTableModel) workload.getModel();
        workloadRows.setRowCount(0);
        for (var row : snapshot.technicianPerformance()) {
            workloadRows.addRow(new Object[] {row.technician().getName(), row.activeTickets()});
        }
        DefaultTableModel submissionRows = (DefaultTableModel) submissions.getModel();
        Object[][] rows = new Object[snapshot.creationTrend().size()][2];
        int row = rows.length;
        for (var entry : snapshot.creationTrend().entrySet()) {
            rows[--row] = new Object[] {entry.getKey(), entry.getValue()};
        }
        submissionRows.setDataVector(rows, new Object[] {"Creation date", "Complaints"});
        reportCards.show(report, "data");
    }

    private static String format(OptionalDouble value, String pattern) {
        return value.isPresent() ? String.format(pattern, value.getAsDouble()) : "N/A";
    }

    private static String formatDuration(Duration value) {
        if (value.isZero()) return "0 s";
        if (value.toSeconds() == 0) return "< 1 s";
        if (value.toMinutes() == 0) return value.toSeconds() + " s";
        if (value.toDays() > 0) return value.toDays() + " d " + value.toHoursPart() + " h";
        if (value.toHours() > 0) return value.toHours() + " h " + value.toMinutesPart() + " m";
        return value.toMinutes() + " m";
    }

    private static JPanel section(String title, Component content) {
        JPanel section = new JPanel(new BorderLayout(0, 4));
        section.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(1, 1, 1, 1),
            BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        section.add(UiColors.heading(title, 13), BorderLayout.NORTH);
        section.add(content, BorderLayout.CENTER);
        return section;
    }

    private static JTable table(String first, String second) {
        JTable table = new JTable(new DefaultTableModel(new Object[] {first, second}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        });
        UiColors.styleTable(table);
        table.setRowHeight(23);
        table.getTableHeader().setPreferredSize(new Dimension(0, 24));
        return table;
    }

    private static JScrollPane scrollTable(JTable table) {
        JScrollPane scroll = UiColors.scroll(table);
        scroll.setColumnHeaderView(table.getTableHeader());
        scroll.setPreferredSize(new Dimension(230, 98));
        return scroll;
    }

    private static final class BarChart extends JPanel {
        private List<Bar> bars = List.of();

        private BarChart(String name) {
            setPreferredSize(new Dimension(230, 136));
            getAccessibleContext().setAccessibleName(name);
        }

        private <E extends Enum<E>> void showCounts(E[] keys, Map<E, Long> counts) {
            List<Bar> rows = new ArrayList<>();
            for (E key : keys) {
                String text = key.name().replace('_', ' ').toLowerCase(Locale.ROOT);
                String label = Character.toUpperCase(text.charAt(0)) + text.substring(1);
                rows.add(new Bar(label, counts.getOrDefault(key, 0L)));
            }
            bars = List.copyOf(rows);
            getAccessibleContext().setAccessibleDescription(bars.stream()
                .map(bar -> bar.label() + " " + bar.count()).reduce((left, right) -> left + ", " + right).orElse(""));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (bars.isEmpty()) return;
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                var font = g.getFontMetrics();
                long maximum = Math.max(1, bars.stream().mapToLong(Bar::count).max().orElse(0));
                int origin = bars.stream().mapToInt(bar -> font.stringWidth(bar.label())).max().orElse(0) + 8;
                int width = getWidth() - origin - font.stringWidth(Long.toString(maximum)) - 9;
                int rowHeight = Math.min(20, (getHeight() - font.getHeight() - 4) / bars.size());
                if (width <= 0 || rowHeight < font.getHeight()) return;
                int axis = bars.size() * rowHeight;
                g.setColor(LINE.color());
                g.drawLine(origin, 0, origin, axis);
                g.drawLine(origin, axis, origin + width, axis);
                for (int row = 0; row < bars.size(); row++) {
                    Bar bar = bars.get(row);
                    int y = row * rowHeight;
                    int length = (int) Math.round((double) bar.count() / maximum * width);
                    int baseline = y + (rowHeight - font.getHeight()) / 2 + font.getAscent();
                    g.setColor(INK.color());
                    g.drawString(bar.label(), 0, baseline);
                    g.setColor(ACCENT.color());
                    if (length > 0) g.fillRect(origin + 1, y + 4, length, rowHeight - 8);
                    g.setColor(INK.color());
                    g.drawString(Long.toString(bar.count()), origin + length + 5, baseline);
                }
                g.setColor(MUTED.color());
                int baseline = axis + font.getAscent() + 3;
                g.drawString("0", origin, baseline);
                g.drawString("Complaints", origin + (width - font.stringWidth("Complaints")) / 2, baseline);
                String scale = Long.toString(maximum);
                g.drawString(scale, origin + width - font.stringWidth(scale), baseline);
            } finally {
                g.dispose();
            }
        }

        private record Bar(String label, long count) {}
    }
}
