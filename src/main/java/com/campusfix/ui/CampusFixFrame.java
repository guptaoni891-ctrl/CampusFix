package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.*;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Role;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.Technician;
import com.campusfix.model.User;
import com.campusfix.persistence.TicketRepository.PartialSaveException;
import com.campusfix.service.AnalyticsService;
import com.campusfix.service.ComplaintQueryService;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.ComplaintService.DuplicateWarning;
import com.campusfix.service.ReportService;
import com.campusfix.service.ReportType;
import com.campusfix.service.ReportingPeriod;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.ValidationException;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;

/** Connects Swing actions to services. The services enforce permissions and workflow rules. */
public final class CampusFixFrame extends JFrame {
    static {
        ThemeManager.initialize();
    }

    private final ComplaintService complaints;
    private final UserDirectory users;
    private final AnalyticsService analytics;
    private final ReportService reports;
    private final WindowPreferences windowPreferences;
    private final JLabel status = new JLabel(" ");
    private User actor;
    private final CardLayout layout = new CardLayout();
    private final JPanel pages = new JPanel(layout);
    private final JPanel navigation = new JPanel(new GridLayout(0, 1, 0, 4));
    private ButtonGroup pageButtons;
    private JToggleButton queueButton;
    private JLabel loginError;
    private ComplaintTablePanel activeTable;
    private ComplaintTablePanel completedTable;
    private AnalyticsPanel statistics;
    private JToggleButton newComplaintButton;
    private JTextField draftTitle;
    private BooleanSupplier hasDraft = () -> false;
    private boolean working;

    public CampusFixFrame(ComplaintService complaints, UserDirectory users) {
        super("CampusFix");
        this.complaints = complaints;
        this.users = users;
        var queries = new ComplaintQueryService(complaints);
        analytics = new AnalyticsService(complaints, queries, users);
        reports = new ReportService(complaints, queries, analytics);
        windowPreferences = new WindowPreferences(this, ThemeManager.preferences());
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (working || !confirmDiscardDraft()) return;
                windowPreferences.save();
                dispose();
            }
        });
        installShortcuts();
        showLogin();
    }

    public void demoLogin(String username) {
        signIn(username, "demo123");
    }

    private void showLogin() {
        if (working) return;
        if (actor != null && !confirmDiscardDraft()) return;
        actor = null;
        hasDraft = () -> false;
        activeTable = null;
        completedTable = null;
        newComplaintButton = null;
        draftTitle = null;
        statistics = null;
        pages.removeAll();
        navigation.removeAll();
        JPanel root = new JPanel(new GridBagLayout());
        CANVAS.background(root);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(1, 1, 1, 1),
            BorderFactory.createEmptyBorder(20, 24, 20, 24)));
        JLabel brand = UiColors.heading("CampusFix", 21);
        loginRow(form, 0, brand, 0);
        JLabel description = new JLabel("Campus maintenance requests");
        MUTED.foreground(description);
        loginRow(form, 1, description, 4);
        JTextField username = new JTextField(21);
        JPasswordField password = new JPasswordField(21);
        loginRow(form, 2, label("Username", username), 16);
        loginRow(form, 3, username, 4);
        loginRow(form, 4, label("Password", password), 12);
        loginRow(form, 5, password, 4);
        JButton signIn = UiColors.PRIMARY.button("Sign in");
        signIn.addActionListener(event -> signIn(username.getText(), new String(password.getPassword())));
        loginRow(form, 6, signIn, 16);
        loginError = new JLabel(" ");
        JLabel errorLabel = loginError;
        ThemeManager.style(errorLabel, () -> errorLabel.setForeground(UiColors.RED.foreground()));
        loginRow(form, 7, loginError, 4);
        getRootPane().setDefaultButton(signIn);
        root.add(form);
        windowPreferences.restore("login", new Dimension(420, 390), new Dimension(360, 374));
        JPanel login = new JPanel(new BorderLayout());
        login.add(themeHeader(), BorderLayout.NORTH);
        login.add(root, BorderLayout.CENTER);
        showPanel(login);
        SwingUtilities.invokeLater(username::requestFocusInWindow);
    }

    private static void loginRow(JPanel form, int row, Component item, int gap) {
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridx = 0;
        cell.gridy = row;
        cell.fill = GridBagConstraints.HORIZONTAL;
        cell.weightx = 1;
        cell.insets = new Insets(gap, 0, 0, 0);
        form.add(item, cell);
    }

    private boolean confirmDiscardDraft() {
        return !hasDraft.getAsBoolean() || UiColors.AMBER.confirm(this,
            "Discard the unfinished complaint and its selected photographs?",
            "Discard draft", "Discard draft", "Keep editing", null);
    }

    private void installShortcuts() {
        int scope = JComponent.WHEN_IN_FOCUSED_WINDOW;
        UiColors.bindKey(getRootPane(), scope, KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK),
            "focusSearch", () -> {
                if (activeTable != null && activeTable.isShowing()) activeTable.focusSearch();
                else if (completedTable != null && completedTable.isShowing()) completedTable.focusSearch();
            });
        UiColors.bindKey(getRootPane(), scope, KeyStroke.getKeyStroke(KeyEvent.VK_N, InputEvent.CTRL_DOWN_MASK),
            "newComplaint", () -> {
                if (newComplaintButton != null && !working) newComplaintButton.doClick(0);
            });
        UiColors.bindKey(getRootPane(), scope, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refresh", () -> {
            if (actor == null || working) return;
            if (statistics != null && statistics.isShowing()) statistics.refresh();
            else refresh();
        });
    }

    private void signIn(String username, String password) {
        if (working) return;
        try {
            actor = users.login(username, password);
            showWorkspace();
        } catch (ValidationException error) {
            loginError.setText(error.getMessage());
        }
    }

    private void showWorkspace() {
        getRootPane().setDefaultButton(null);
        pages.removeAll();
        navigation.removeAll();
        navigation.setOpaque(false);
        pageButtons = new ButtonGroup();
        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar(), BorderLayout.WEST);

        String queue = switch (actor.getRole()) {
            case STUDENT -> "My complaints";
            case ADMIN -> "All complaints";
            case TECHNICIAN -> "Assigned complaints";
        };
        activeTable = ticketTable(queue, true);
        queueButton = addPage(queue, activeTable);
        completedTable = null;
        statistics = null;
        switch (actor.getRole()) {
            case STUDENT -> {
                newComplaintButton = addPage("New complaint", complaintForm());
                newComplaintButton.setToolTipText("New complaint (Ctrl+N)");
                newComplaintButton.addActionListener(event -> SwingUtilities.invokeLater(draftTitle::requestFocusInWindow));
            }
            case TECHNICIAN -> {
                completedTable = ticketTable("Completed complaints", false);
                addPage("Completed complaints", completedTable);
            }
            case ADMIN -> {
                statistics = new AnalyticsPanel(analytics, actor, this::export);
                addPage("Statistics", statistics).addActionListener(event -> statistics.refresh());
            }
        }
        queueButton.doClick(0);
        pages.setBorder(BorderFactory.createEmptyBorder(4, 16, 16, 16));
        CANVAS.background(pages);
        JPanel workspace = new JPanel(new BorderLayout());
        workspace.add(themeHeader(), BorderLayout.NORTH);
        workspace.add(pages, BorderLayout.CENTER);
        root.add(workspace, BorderLayout.CENTER);
        status.setFont(status.getFont().deriveFont(Font.PLAIN, 12f));
        MUTED.foreground(status);
        status.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(1, 0, 0, 0),
            BorderFactory.createEmptyBorder(4, 16, 4, 16)));
        root.add(status, BorderLayout.SOUTH);
        windowPreferences.restore("workspace", new Dimension(1200, 660), new Dimension(820, 450));
        showPanel(root);
        refresh();
    }

    private JPanel themeHeader() {
        JPanel header = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        CANVAS.background(header);
        header.setBorder(BorderFactory.createEmptyBorder(6, 10, 3, 10));
        JComboBox<String> theme = new JComboBox<>(new String[] {"Light", "Dark"});
        theme.setPreferredSize(new Dimension(theme.getPreferredSize().width, 32));
        theme.setSelectedIndex(ThemeManager.isDark() ? 1 : 0);
        theme.addActionListener(event -> ThemeManager.setTheme(
            theme.getSelectedIndex() == 1 ? ThemeManager.Theme.DARK : ThemeManager.Theme.LIGHT));
        header.add(label("Theme", theme));
        header.add(theme);
        return header;
    }

    private JPanel sidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        SIDEBAR.background(sidebar);
        sidebar.setBorder(BorderFactory.createCompoundBorder(
            UiColors.edge(0, 0, 0, 1),
            BorderFactory.createEmptyBorder(20, 12, 12, 12)));
        JLabel brand = UiColors.heading("CampusFix", 19);
        brand.setBorder(BorderFactory.createEmptyBorder(0, 8, 16, 8));
        JPanel destinations = new JPanel(new BorderLayout());
        destinations.setOpaque(false);
        destinations.add(brand, BorderLayout.NORTH);
        destinations.add(navigation, BorderLayout.CENTER);
        sidebar.add(destinations, BorderLayout.NORTH);

        JPanel account = new JPanel();
        account.setLayout(new BoxLayout(account, BoxLayout.Y_AXIS));
        account.setOpaque(false);
        account.setBorder(BorderFactory.createCompoundBorder(
            UiColors.edge(1, 0, 0, 0),
            BorderFactory.createEmptyBorder(12, 8, 0, 8)));
        JLabel name = UiColors.heading(actor.getName(), 13);
        name.setToolTipText(actor.getName());
        account.add(name);
        String role = switch (actor.getRole()) {
            case ADMIN -> "Administrator";
            case STUDENT -> "Student";
            case TECHNICIAN -> "Technician";
        };
        JLabel roleLabel = new JLabel(role);
        MUTED.foreground(roleLabel);
        roleLabel.setBorder(BorderFactory.createEmptyBorder(2, 0, 12, 0));
        roleLabel.setMaximumSize(new Dimension(Integer.MAX_VALUE, roleLabel.getPreferredSize().height));
        account.add(roleLabel);
        JButton logout = UiColors.GREY.button("Sign out");
        logout.addActionListener(event -> showLogin());
        account.add(logout);
        sidebar.add(account, BorderLayout.SOUTH);
        sidebar.setPreferredSize(new Dimension(180, 0));
        return sidebar;
    }

    private JToggleButton addPage(String title, JPanel panel) {
        pages.add(panel, title);
        JToggleButton button = new JToggleButton(title);
        button.setContentAreaFilled(false);
        button.setOpaque(true);
        button.setHorizontalAlignment(SwingConstants.LEADING);
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createCompoundBorder(UiColors.focusBorder(SIDEBAR::color),
            BorderFactory.createEmptyBorder(7, 8, 7, 8)));
        button.setRolloverEnabled(true);
        Runnable paint = () -> {
            button.setBackground(button.isSelected() || button.getModel().isRollover()
                ? SELECTED.color() : SIDEBAR.color());
            button.setForeground(button.isSelected() ? SELECTED_TEXT.color() : INK.color());
        };
        ThemeManager.style(button, paint);
        button.addChangeListener(event -> paint.run());
        button.addActionListener(event -> layout.show(pages, title));
        pageButtons.add(button);
        navigation.add(button);
        return button;
    }

    private JButton command(String name, Runnable action) {
        JButton button = UiColors.GREY.button(name);
        button.addActionListener(event -> { if (!working) action.run(); });
        return button;
    }

    private ComplaintTablePanel ticketTable(String title, boolean canUpdate) {
        User viewer = actor;
        ComplaintTablePanel panel = new ComplaintTablePanel(viewer.getRole() == Role.ADMIN);
        String empty = switch (viewer.getRole()) {
            case STUDENT -> "No complaints yet. Choose New complaint to submit one.";
            case ADMIN -> "No complaints have been submitted.";
            case TECHNICIAN -> canUpdate ? "No active complaints are assigned to you." : "No completed complaints yet.";
        };
        panel.title(title, empty);
        panel.details(this::openDetails);
        panel.evidence(ticket -> openDetails(ticket.getId(), true));
        if (viewer.getRole() == Role.ADMIN) {
            panel.enableMultipleSelection();
            panel.action("Assign technician", UiColors.PRIMARY, row -> complaints.canAssign(viewer, row.complaint()),
                row -> "Assign technician", this::assign);
        }
        if (canUpdate && viewer.getRole() != Role.STUDENT) {
            boolean technician = viewer.getRole() == Role.TECHNICIAN;
            panel.action("Update status", technician ? UiColors.PRIMARY : UiColors.GREY,
                row -> complaints.nextStatus(viewer, row.complaint()) != null,
                row -> {
                    Status target = complaints.nextStatus(viewer, row.complaint());
                    if (technician && target == Status.IN_PROGRESS) return "Start work";
                    if (technician && target == Status.RESOLVED) return "Resolve complaint";
                    return "Update status";
                }, this::advance);
        }
        JButton refresh = command("Refresh", this::refresh);
        refresh.setToolTipText("Refresh complaints (F5)");
        panel.utility(refresh);
        panel.exportButton(command("Export CSV…", () -> exportQueue(panel)));
        return panel;
    }

    private JPanel complaintForm() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createCompoundBorder(UiColors.edge(1, 1, 1, 1),
            BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        JTextField title = new JTextField(30);
        draftTitle = title;
        JTextField location = new JTextField(30);
        JComboBox<Category> category = new JComboBox<>(Category.values());
        JComboBox<Severity> priority = new JComboBox<>(Severity.values());
        int inputHeight = title.getPreferredSize().height;
        for (JComboBox<?> input : List.of(category, priority)) {
            input.setPreferredSize(new Dimension(input.getPreferredSize().width, inputHeight));
        }
        priority.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                super.getListCellRendererComponent(list, value, index, selected, focused);
                if (!selected && value instanceof Severity severity) UiColors.priority(severity).apply(this);
                return this;
            }
        });
        Runnable paintPriority = () -> {
            if (priority.getSelectedItem() instanceof Severity severity) UiColors.priority(severity).apply(priority);
        };
        ThemeManager.style(priority, paintPriority);
        priority.addActionListener(event -> paintPriority.run());
        JTextArea description = new JTextArea(6, 38);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        UiColors.formTraversal(description);
        field(panel, 0, "Title", title);
        field(panel, 1, "Location", location);
        field(panel, 2, "Category", category);
        field(panel, 3, "Priority", priority);
        field(panel, 4, "Description", new JScrollPane(description));
        SelectedPhotosPanel photos = new SelectedPhotosPanel(this::choosePhoto);
        field(panel, 5, "", photos);
        hasDraft = () -> !title.getText().isEmpty() || !location.getText().isEmpty()
            || !description.getText().isEmpty() || !photos.sources().isEmpty()
            || category.getSelectedIndex() != 0 || priority.getSelectedIndex() != 0;
        JButton submit = UiColors.PRIMARY.button("Submit complaint");
        submit.addActionListener(event -> {
            User student = actor;
            String ticketTitle = title.getText();
            String details = description.getText();
            String place = location.getText();
            Category selectedCategory = (Category) category.getSelectedItem();
            Severity selectedPriority = (Severity) priority.getSelectedItem();
            List<Path> selectedPhotos = photos.sources();
            Runnable afterSave = () -> {
                if (!ticketTitle.equals(title.getText()) || !details.equals(description.getText())
                    || !place.equals(location.getText()) || selectedCategory != category.getSelectedItem()
                    || selectedPriority != priority.getSelectedItem() || !selectedPhotos.equals(photos.sources())) {
                    refresh();
                    return;
                }
                title.setText("");
                location.setText("");
                description.setText("");
                category.setSelectedIndex(0);
                priority.setSelectedIndex(0);
                photos.clear();
                queueButton.doClick(0);
                refresh();
            };
            runTask(this, "Checking for a matching complaint…",
                () -> complaints.submit(student, ticketTitle, details, place, selectedCategory, selectedPriority,
                    selectedPhotos),
                warning -> {
                    if (warning.isEmpty()) {
                        afterSave.run();
                        return;
                    }
                    showDuplicateWarning(warning.get(), () -> runTask(this, "Saving complaint…",
                        () -> complaints.create(student, ticketTitle, details, place, selectedCategory,
                            selectedPriority, selectedPhotos),
                        saved -> afterSave.run(), afterSave));
                }, afterSave);
        });
        field(panel, 6, "", submit);
        JPanel body = new JPanel(new GridBagLayout());
        CANVAS.background(body);
        GridBagConstraints position = new GridBagConstraints();
        position.weightx = 1;
        position.weighty = 1;
        position.anchor = GridBagConstraints.NORTHWEST;
        position.fill = GridBagConstraints.HORIZONTAL;
        body.add(panel, position);
        JScrollPane scroll = UiColors.scroll(body);
        scroll.setBorder(null);
        JPanel page = new JPanel(new BorderLayout(0, 12));
        page.setOpaque(false);
        page.add(UiColors.heading("New complaint", 18), BorderLayout.NORTH);
        page.add(scroll, BorderLayout.CENTER);
        return page;
    }

    private void showDuplicateWarning(DuplicateWarning match, Runnable continueSubmission) {
        boolean canView = match.reference() != null;
        String text = "An unresolved maintenance complaint may cover this issue.\n\n";
        if (canView) {
            text += "Complaint #" + match.reference() + "\n"
                + "Location: " + match.location() + "\nCategory: " + match.category() + "\n";
        }
        text += "Status: " + match.status().name().replace('_', ' ') + "\n\n"
            + "It was flagged because the location and category match and the wording is similar.";
        JTextArea summary = new JTextArea(text, 0, 36);
        summary.setEditable(false);
        summary.setLineWrap(true);
        summary.setWrapStyleWord(true);
        summary.setFont(new JLabel().getFont());
        summary.setSize(summary.getPreferredSize().width, Short.MAX_VALUE);
        UiColors.AMBER.apply(summary);
        Object[] options = canView
            ? new Object[] {"Cancel Submission", "View Complaint", "Continue Anyway"}
            : new Object[] {"Cancel Submission", "Continue Anyway"};
        int choice = JOptionPane.showOptionDialog(this, summary, "Potential duplicate complaint",
            JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        if (choice == options.length - 1) {
            continueSubmission.run();
        } else if (canView && choice == 1) {
            openDetails(match.reference());
        }
    }

    private void choosePhoto(SelectedPhotosPanel photos) {
        User student = actor;
        choosePhoto(this, photos, path -> complaints.previewSelectedPhoto(student, path));
    }

    private void choosePhoto(Component owner, SelectedPhotosPanel photos,
                             Function<Path, ComplaintService.PhotoPreview> preview) {
        if (working) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Attach a photograph");
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter("Photographs (*.jpg, *.jpeg, *.png)", "jpg", "jpeg", "png"));
        if (chooser.showOpenDialog(owner) != JFileChooser.APPROVE_OPTION) return;

        Path source = chooser.getSelectedFile().toPath();
        runTask(owner, "Reading photograph…", () -> preview.apply(source),
            photo -> photos.addPhoto(source, photo, () -> !working));
    }

    private static JLabel label(String title, Component component) {
        JLabel label = new JLabel(title);
        label.setLabelFor(component instanceof JScrollPane scroll ? scroll.getViewport().getView() : component);
        return label;
    }

    private static void field(JPanel panel, int row, String title, Component component) {
        GridBagConstraints cell = new GridBagConstraints();
        cell.gridx = 0;
        cell.gridy = row;
        cell.insets = new Insets(4, 8, 4, 8);
        cell.anchor = GridBagConstraints.LINE_START;
        if (component instanceof JScrollPane) cell.anchor = GridBagConstraints.FIRST_LINE_START;
        cell.ipadx = 12;
        panel.add(label(title, component), cell);
        cell.gridx = 1;
        cell.ipadx = 0;
        cell.weightx = 1;
        cell.fill = component instanceof JButton ? GridBagConstraints.NONE : GridBagConstraints.HORIZONTAL;
        panel.add(component, cell);
    }

    private void refresh() {
        User viewer = actor;
        runTask("Loading complaints…", () -> {
            List<ComplaintTablePanel.Row> current = new ArrayList<>();
            List<ComplaintTablePanel.Row> completed = new ArrayList<>();
            for (Complaint ticket : complaints.visibleTo(viewer)) {
                var details = complaints.queueDetails(viewer, ticket);
                var review = details.resolution();
                var row = new ComplaintTablePanel.Row(ticket,
                    details.technician() == null ? "Unassigned" : details.technician(), review.sla(),
                    review.reopened(), details.hasEvidence());
                if (viewer.getRole() == Role.TECHNICIAN && ticket.getStatus() == Status.RESOLVED) {
                    completed.add(row);
                } else {
                    current.add(row);
                }
            }
            return new WorkspaceRows(current, completed);
        }, rows -> {
            activeTable.showRows(rows.current());
            if (completedTable != null) completedTable.showRows(rows.completed());
            if (statistics != null && statistics.isShowing()) statistics.refresh();
        });
    }

    private void openDetails(Complaint selected) {
        openDetails(selected.getId());
    }

    private void openDetails(int id) {
        openDetails(id, false);
    }

    private void openDetails(int id, boolean evidenceOnly) {
        User viewer = actor;
        runTask("Loading complaint details…", () -> {
            Complaint ticket = complaints.get(viewer, id);
            var history = complaints.eventsFor(viewer, id);
            var photographs = Stream.concat(ticket.getAttachments().stream(),
                    history.stream().flatMap(event -> event.getRepairPhotographs().stream()))
                .map(attachment -> new ComplaintDetailDialog.Photograph(attachment,
                    complaints.attachmentImage(viewer, id, attachment.id()).orElse(null)))
                .toList();
            return new ComplaintDetailDialog.Details(ticket, technicianName(ticket),
                complaints.resolutionReview(ticket, history), history, photographs);
        }, details -> {
            if (evidenceOnly) {
                ComplaintDetailDialog.showEvidence(this, details);
                return;
            }
            var action = ComplaintDetailDialog.show(this, details, viewer.getRole(), users);
            if (action == null) return;
            long cycle = details.review().cycleId();
            runTask("Saving complaint activity…", () -> {
                switch (action.type()) {
                    case NOTE -> {
                        if (viewer.getRole() == Role.TECHNICIAN) complaints.addProgressNote(viewer, id, action.text());
                        else complaints.addComment(viewer, id, action.text());
                    }
                    case CONFIRM -> complaints.confirmResolution(viewer, id, cycle, action.rating(), action.text());
                    case REOPEN -> complaints.reopen(viewer, id, cycle, action.text());
                }
                return null;
            }, ignored -> {
                if (action.type() == ComplaintDetailDialog.ActionType.REOPEN) refresh();
                else openDetails(id);
            });
        });
    }

    private String technicianName(Complaint ticket) {
        String name = complaints.assignedTechnicianName(ticket);
        return name == null ? "Unassigned" : name;
    }

    private void assign(Complaint ticket) {
        User admin = actor;
        runTask("Loading technicians…", () -> complaints.recommendTechnicians(admin, ticket.getId()), options -> {
            JComboBox<Technician> choices = new JComboBox<>();
            for (var option : options) {
                if (!option.technician().getId().equals(ticket.getTechnicianId())) choices.addItem(option.technician());
            }
            if (choices.getItemCount() == 0) {
                showWarning("No other technicians are available.");
                return;
            }
            boolean confirmed = UiColors.PRIMARY.confirm(this,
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
        User operator = actor;
        Status target = complaints.nextStatus(operator, ticket);
        if (target == Status.IN_PROGRESS) {
            runTask("Saving status…", () -> {
                complaints.changeStatus(operator, ticket.getId(), target);
                return null;
            }, ignored -> refresh());
        } else if (target == Status.RESOLVED) {
            resolve(ticket.getId(), operator);
        }
    }

    private void resolve(int complaintId, User operator) {
        JTextArea resolutionNote = new JTextArea(3, 34);
        JTextArea repairNote = new JTextArea(3, 34);
        for (JTextArea note : List.of(resolutionNote, repairNote)) {
            note.setLineWrap(true);
            note.setWrapStyleWord(true);
            UiColors.formTraversal(note);
        }
        var photos = new SelectedPhotosPanel("Repair photographs",
            panel -> choosePhoto(SwingUtilities.getWindowAncestor(panel), panel,
                source -> complaints.previewRepairPhoto(operator, complaintId, source)));
        JPanel form = new JPanel(new GridBagLayout());
        field(form, 0, "Resolution note (at least 10 characters)", UiColors.scroll(resolutionNote));
        field(form, 1, "Repair note (optional)", UiColors.scroll(repairNote));
        field(form, 2, "", photos);
        JPanel body = new JPanel(new BorderLayout());
        body.add(form, BorderLayout.NORTH);
        var content = UiColors.scroll(body);
        content.setBorder(null);
        content.getVerticalScrollBar().setUnitIncrement(18);
        var display = getGraphicsConfiguration();
        var usable = display.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(display);
        Dimension preferred = form.getPreferredSize();
        content.setPreferredSize(new Dimension(
            Math.min(preferred.width + 22, usable.width - insets.left - insets.right - 70),
            Math.min(preferred.height + 58, usable.height - insets.top - insets.bottom - 110)));
        JButton cancel = UiColors.GREY.button("Cancel");
        JButton save = UiColors.PRIMARY.button("Resolve");
        var pane = new JOptionPane(content, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
            null, new Object[] {cancel, save}, null);
        var dialog = pane.createDialog(this, "Resolve complaint");
        dialog.setResizable(true);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.getRootPane().setDefaultButton(null);
        Runnable dismiss = () -> {
            if (working) return;
            boolean hasChanges = !resolutionNote.getText().isEmpty() || !repairNote.getText().isEmpty()
                || !photos.sources().isEmpty();
            if (!hasChanges || UiColors.AMBER.confirm(dialog, "Discard the notes and selected repair photographs?",
                    "Discard resolution draft", "Discard draft", "Keep editing", null)) dialog.dispose();
        };
        UiColors.escape(dialog, dismiss);
        cancel.addActionListener(event -> dismiss.run());
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                dismiss.run();
            }
        });
        save.addActionListener(event -> {
            String resolution = resolutionNote.getText();
            String repair = repairNote.getText();
            List<Path> sources = photos.sources();
            runTask(dialog, "Saving resolution…", () -> {
                complaints.resolve(operator, complaintId, resolution, repair, sources);
                return null;
            }, ignored -> dialog.dispose(), dialog::dispose);
        });
        SwingUtilities.invokeLater(resolutionNote::requestFocusInWindow);
        try {
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
        }
        refresh();
    }

    private void exportQueue(ComplaintTablePanel table) {
        if (actor.getRole() != Role.ADMIN) {
            export(null, ReportingPeriod.ALL_TIME, table.visibleIds());
            return;
        }
        List<Integer> selected = table.selectedIds();
        Object[] options = selected.isEmpty()
            ? new Object[] {"All complaints", "Filtered complaints", "Cancel"}
            : new Object[] {"All complaints", "Filtered complaints", "Selected complaints", "Cancel"};
        int scope = JOptionPane.showOptionDialog(this, "Choose the complaints to export.", "Export CSV",
            JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]);
        switch (scope) {
            case 0 -> export(ReportType.ALL_COMPLAINTS, ReportingPeriod.ALL_TIME);
            case 1 -> export(null, ReportingPeriod.ALL_TIME, table.visibleIds());
            case 2 -> {
                if (!selected.isEmpty()) export(null, ReportingPeriod.ALL_TIME, selected);
            }
            default -> { }
        }
    }

    private void export(ReportType type, ReportingPeriod period) {
        export(type, period, List.of());
    }

    private void export(ReportType type, ReportingPeriod period, List<Integer> ids) {
        if (working) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new FileNameExtensionFilter("CSV files (*.csv)", "csv"));
        String filename = "CampusFix_Complaints_" + LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE) + ".csv";
        if (type == ReportType.SLA_SUMMARY || type == ReportType.TECHNICIAN_SUMMARY) filename = "campusfix.csv";
        chooser.setSelectedFile(new java.io.File(filename));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path destination;
        boolean replaceExisting;
        try {
            Path chosen = chooser.getSelectedFile().toPath().toAbsolutePath();
            if (chosen.getFileName() == null) {
                showError(this, new IOException("Choose a filename for the CSV report."));
                return;
            }
            destination = chosen.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".csv")
                ? chosen : chosen.resolveSibling(chosen.getFileName() + ".csv");
            replaceExisting = Files.exists(destination, LinkOption.NOFOLLOW_LINKS);
        } catch (InvalidPathException | SecurityException error) {
            showError(this, new IOException("Could not save CSV. " + error.getMessage(), error));
            return;
        }
        if (replaceExisting && !UiColors.AMBER.confirm(this,
            "Replace the existing file " + destination.getFileName() + "?", "Confirm overwrite",
            "Replace file", "Cancel", null)) return;
        User viewer = actor;
        runTask("Exporting…", () -> {
            try {
                if (type == null) reports.exportVisibleSelection(viewer, destination, ids, replaceExisting);
                else reports.export(viewer, destination, type, analytics.creationFilter(period), replaceExisting);
            } catch (AccessDeniedException | SecurityException error) {
                throw new IOException("Permission denied while saving " + destination.getFileName() + ".", error);
            } catch (FileAlreadyExistsException error) {
                throw new IOException(destination.getFileName() + " already exists. Export again to confirm replacement.",
                    error);
            } catch (IOException error) {
                throw new IOException("Could not save " + destination.getFileName() + ". " + error.getMessage(), error);
            }
            return destination;
        }, saved -> UiColors.GREEN.message(this, "Saved " + saved.getFileName(), "Message",
            JOptionPane.INFORMATION_MESSAGE));
    }

    private <T> void runTask(String message, Callable<T> task, Consumer<T> finished) {
        runTask(this, message, task, finished);
    }

    private <T> void runTask(Component owner, String message, Callable<T> task, Consumer<T> finished) {
        runTask(owner, message, task, finished, this::refresh);
    }

    private <T> void runTask(Component owner, String message, Callable<T> task, Consumer<T> finished,
                             Runnable afterPartialSave) {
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
                    showError(owner, error);
                } catch (ExecutionException error) {
                    Throwable cause = error.getCause();
                    showError(owner, cause);
                    if (cause instanceof PartialSaveException) afterPartialSave.run();
                }
            }
        }.execute();
    }

    private void showError(Component owner, Throwable error) {
        String message = error.getMessage();
        UiColors.RED.message(owner, message == null ? "The operation failed." : message,
            "CampusFix", JOptionPane.ERROR_MESSAGE);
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
                                 List<ComplaintTablePanel.Row> completed) {}
}
