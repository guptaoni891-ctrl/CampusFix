package com.campusfix.ui;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Role;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.Technician;
import com.campusfix.model.User;
import com.campusfix.service.AnalyticsService;
import com.campusfix.service.ComplaintFilter;
import com.campusfix.service.ComplaintQueryService;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.ReportService;
import com.campusfix.service.ReportType;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

/** Connects Swing actions to services. The services enforce permissions and workflow rules. */
public final class CampusFixFrame extends JFrame {
    private final ComplaintService complaints;
    private final UserDirectory users;
    private final AnalyticsService analytics;
    private final ReportService reports;
    private final JLabel status = new JLabel(" ");
    private User actor;
    private JTabbedPane tabs;
    private ComplaintTablePanel activeTable;
    private ComplaintTablePanel completedTable;
    private JLabel totalComplaints;
    private final Map<Status, JLabel> statusTotals = new EnumMap<>(Status.class);
    private boolean working;

    public CampusFixFrame(ComplaintService complaints, UserDirectory users) {
        super("CampusFix");
        this.complaints = complaints;
        this.users = users;
        ComplaintQueryService queries = new ComplaintQueryService(complaints);
        analytics = new AnalyticsService(complaints, queries, users);
        reports = new ReportService(complaints, queries, analytics);
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(940, 600);
        setMinimumSize(new Dimension(780, 460));
        setLocationRelativeTo(null);
        showLogin();
    }

    public void demoLogin(String username) {
        signIn(username, "demo123");
    }

    private void showLogin() {
        actor = null;
        setJMenuBar(null);
        JPanel root = new JPanel(new GridBagLayout());
        JPanel form = form("CampusFix sign in");
        JTextField username = new JTextField(19);
        JPasswordField password = new JPasswordField(19);
        field(form, 0, "Username", username);
        field(form, 1, "Password", password);
        JButton signIn = new JButton("Sign in");
        signIn.addActionListener(event -> signIn(username.getText(), new String(password.getPassword())));
        field(form, 2, "", signIn);
        getRootPane().setDefaultButton(signIn);
        root.add(form);
        showPanel(root);
    }

    private void signIn(String username, String password) {
        if (working) return;
        try {
            actor = users.login(username, password);
            showWorkspace();
        } catch (ValidationException error) {
            showError(error);
        }
    }

    private void showWorkspace() {
        getRootPane().setDefaultButton(null);
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        JLabel heading = new JLabel("  " + actor.getDisplayName());
        heading.setOpaque(true);
        heading.setBackground(new Color(45, 66, 92));
        heading.setForeground(Color.WHITE);
        heading.setBorder(BorderFactory.createEmptyBorder(8, 5, 8, 5));
        root.add(heading, BorderLayout.NORTH);

        tabs = new JTabbedPane();
        activeTable = ticketTable(true);
        completedTable = null;
        totalComplaints = null;
        statusTotals.clear();
        tabs.addTab(actor.getRole() == Role.STUDENT ? "My complaints"
            : actor.getRole() == Role.ADMIN ? "All complaints" : "Assigned complaints", activeTable);
        if (actor.getRole() == Role.STUDENT) tabs.addTab("New complaint", complaintForm());
        if (actor.getRole() == Role.TECHNICIAN) {
            completedTable = ticketTable(false);
            tabs.addTab("Completed complaints", completedTable);
        }
        if (actor.getRole() == Role.ADMIN) {
            JPanel summary = form("Complaint totals by status");
            JPanel totals = new JPanel(new GridLayout(0, 1, 0, 3));
            totalComplaints = UiColors.GREY.label("Total: …");
            totals.add(totalComplaints);
            for (Status state : Status.values()) {
                JLabel count = UiColors.status(state).label(state + ": …");
                statusTotals.put(state, count);
                totals.add(count);
            }
            field(summary, 0, "", totals);
            summary.setPreferredSize(new Dimension(255, summary.getPreferredSize().height));
            JPanel summaryPage = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 14, 14));
            summaryPage.add(summary);
            tabs.addTab("Statistics", summaryPage);
        }
        root.add(tabs, BorderLayout.CENTER);
        root.add(status, BorderLayout.SOUTH);
        setJMenuBar(menu());
        showPanel(root);
        refresh();
    }

    private JMenuBar menu() {
        JMenuBar bar = new JMenuBar();
        JMenu file = new JMenu("File");
        item(file, "Refresh", this::refresh);
        item(file, "Export visible complaints…", () -> export(null));
        if (actor.getRole() == Role.ADMIN) {
            item(file, "Export deadline summary…", () -> export(ReportType.SLA_SUMMARY));
            item(file, "Export technician summary…", () -> export(ReportType.TECHNICIAN_SUMMARY));
        }
        item(file, "Sign out", this::showLogin);
        bar.add(file);
        return bar;
    }

    private void item(JMenu menu, String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(event -> { if (!working) action.run(); });
        menu.add(item);
    }

    private ComplaintTablePanel ticketTable(boolean canUpdate) {
        ComplaintTablePanel panel = new ComplaintTablePanel();
        panel.action("View details", UiColors.GREY, this::openDetails);
        if (actor.getRole() == Role.ADMIN) panel.action("Assign technician", UiColors.BLUE, this::assign);
        if (canUpdate && actor.getRole() != Role.STUDENT) {
            panel.action("Update status", UiColors.GREY, this::advance);
        }
        return panel;
    }

    private JPanel complaintForm() {
        JPanel panel = form("Complaint details");
        JTextField title = new JTextField(30);
        JTextField location = new JTextField(30);
        JComboBox<Category> category = new JComboBox<>(Category.values());
        JComboBox<Severity> priority = new JComboBox<>(Severity.values());
        priority.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (!selected && value instanceof Severity severity) UiColors.priority(severity).apply(this);
                return this;
            }
        });
        UiColors.priority((Severity) priority.getSelectedItem()).apply(priority);
        priority.addActionListener(event -> {
            if (priority.getSelectedItem() instanceof Severity severity) UiColors.priority(severity).apply(priority);
        });
        JTextArea description = new JTextArea(5, 30);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        field(panel, 0, "Title", title);
        field(panel, 1, "Location", location);
        field(panel, 2, "Category", category);
        field(panel, 3, "Priority", priority);
        field(panel, 4, "Description", new JScrollPane(description));
        JButton submit = UiColors.BLUE.button("Submit complaint");
        submit.addActionListener(event -> {
            User student = actor;
            String ticketTitle = title.getText();
            String details = description.getText();
            String place = location.getText();
            Category selectedCategory = (Category) category.getSelectedItem();
            Severity selectedPriority = (Severity) priority.getSelectedItem();
            runTask("Saving complaint…",
                () -> complaints.create(student, ticketTitle, details, place, selectedCategory, selectedPriority),
                saved -> {
                    title.setText("");
                    location.setText("");
                    description.setText("");
                    tabs.setSelectedComponent(activeTable);
                    refresh();
                });
        });
        field(panel, 5, "", submit);
        JPanel page = new JPanel(new GridBagLayout());
        page.add(panel);
        return page;
    }

    private static JPanel form(String title) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(title),
            BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        return panel;
    }

    private static void field(JPanel panel, int row, String title, Component component) {
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridy = row;
        cell.insets = new Insets(4, 5, 4, 5);
        cell.anchor = GridBagConstraints.LINE_START;
        JLabel label = new JLabel(title);
        label.setLabelFor(component);
        panel.add(label, cell);
        cell.gridx = 1;
        cell.weightx = 1;
        cell.fill = GridBagConstraints.HORIZONTAL;
        panel.add(component, cell);
    }

    private void refresh() {
        User viewer = actor;
        runTask("Loading complaints…", () -> {
            List<ComplaintTablePanel.Row> current = new ArrayList<>();
            List<ComplaintTablePanel.Row> completed = new ArrayList<>();
            List<Complaint> visible = complaints.visibleTo(viewer);
            for (Complaint ticket : visible) {
                User technician = users.byId(ticket.getTechnicianId());
                var row = new ComplaintTablePanel.Row(ticket, technician == null ? "" : technician.getName(),
                    complaints.slaFor(ticket));
                if (viewer.getRole() == Role.TECHNICIAN && ticket.getStatus() == Status.RESOLVED) {
                    completed.add(row);
                } else {
                    current.add(row);
                }
            }
            Map<Status, Long> counts = viewer.getRole() == Role.ADMIN ? analytics.countByStatus(visible) : Map.of();
            return new WorkspaceRows(current, completed, counts);
        }, rows -> {
            activeTable.showRows(rows.current());
            if (completedTable != null) completedTable.showRows(rows.completed());
            if (totalComplaints != null) {
                totalComplaints.setText("Total: " + rows.current().size());
                statusTotals.forEach((state, count) -> count.setText(state + ": " + rows.counts().get(state)));
            }
        });
    }

    private void openDetails(Complaint selected) {
        User viewer = actor;
        int id = selected.getId();
        runTask("Loading history…", () -> {
            Complaint ticket = complaints.get(viewer, id);
            return new ComplaintDetailDialog.Details(ticket, complaints.slaFor(ticket), complaints.eventsFor(viewer, id));
        }, details -> {
            String note = ComplaintDetailDialog.show(this, details, viewer.getRole());
            if (note == null) return;
            runTask("Saving note…", () -> {
                if (viewer.getRole() == Role.TECHNICIAN) complaints.addProgressNote(viewer, id, note);
                else complaints.addComment(viewer, id, note);
                return null;
            }, ignored -> openDetails(selected));
        });
    }

    private void assign(Complaint ticket) {
        User admin = actor;
        runTask("Loading technicians…", () -> complaints.recommendTechnicians(admin, ticket.getId()), options -> {
            if (options.isEmpty()) {
                showWarning("No technicians are available.");
                return;
            }
            JComboBox<Technician> choices = new JComboBox<>();
            for (var option : options) choices.addItem(option.technician());
            boolean confirmed = UiColors.BLUE.confirm(this,
                "Technicians are ordered by specialty match and active workload.", choices,
                "Assign technician", "Assign");
            if (!confirmed) return;
            Technician selected = (Technician) choices.getSelectedItem();
            runTask("Saving assignment…", () -> {
                complaints.assign(admin, ticket.getId(), selected);
                return null;
            }, ignored -> refresh());
        });
    }

    private void advance(Complaint ticket) {
        if (working) return;
        Status next;
        String note;
        if (ticket.getStatus() == Status.ASSIGNED) {
            next = Status.IN_PROGRESS;
            note = null;
        } else if (ticket.getStatus() == Status.IN_PROGRESS) {
            next = Status.RESOLVED;
            note = UiColors.GREEN.prompt(this, "Resolution note (at least 10 characters)",
                "Resolve complaint", "Resolve");
            if (note == null) return;
        } else {
            showWarning("Only assigned or in-progress complaints can advance.");
            return;
        }
        User operator = actor;
        runTask("Saving status…", () -> {
            complaints.changeStatus(operator, ticket.getId(), next, note);
            return null;
        }, ignored -> refresh());
    }

    private void export(ReportType type) {
        var selected = tabs.getSelectedComponent();
        if (type == null && !(selected instanceof ComplaintTablePanel)) {
            showWarning("Open a complaint tab before exporting visible rows.");
            return;
        }
        List<Integer> ids = selected instanceof ComplaintTablePanel table ? table.visibleIds() : List.of();
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("campusfix.csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path file = chooser.getSelectedFile().toPath();
        User viewer = actor;
        runTask("Exporting…", () -> {
            if (type == null) reports.exportVisibleSelection(viewer, file, ids);
            else reports.export(viewer, file, type, ComplaintFilter.none());
            return file;
        }, saved -> UiColors.GREEN.message(this, "Saved " + saved.getFileName(), "Message",
            JOptionPane.INFORMATION_MESSAGE));
    }

    private <T> void runTask(String message, Callable<T> task, Consumer<T> finished) {
        if (working) return;
        working = true;
        status.setText(message);
        new SwingWorker<T, Void>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                working = false;
                status.setText("Storage: " + complaints.persistenceMode());
                try {
                    finished.accept(get());
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    showError(error);
                } catch (ExecutionException error) {
                    showError(error.getCause());
                }
            }
        }.execute();
    }

    private void showError(Throwable error) {
        UiColors.RED.message(this, error.getMessage(), "CampusFix", JOptionPane.ERROR_MESSAGE);
    }

    private void showWarning(String message) {
        UiColors.AMBER.message(this, message, "CampusFix", JOptionPane.WARNING_MESSAGE);
    }

    private void showPanel(JPanel panel) {
        setContentPane(panel);
        revalidate();
        repaint();
    }

    private record WorkspaceRows(List<ComplaintTablePanel.Row> current,
                                 List<ComplaintTablePanel.Row> completed, Map<Status, Long> counts) {}
}
