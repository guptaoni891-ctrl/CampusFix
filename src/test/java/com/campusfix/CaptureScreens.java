package com.campusfix;

import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.DemoSeeder;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.WeightedPriorityScorer;
import com.campusfix.ui.CampusFixFrame;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JFileChooser;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JMenuItem;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

/** Captures live Swing component trees without recording the surrounding desktop. */
public final class CaptureScreens {
    private static final Instant SEED_TIME = Instant.parse("2026-11-30T00:00:00Z");
    private static final Clock TEST_CLOCK = Clock.fixed(SEED_TIME.plus(22, ChronoUnit.HOURS), ZoneOffset.UTC);

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "docs/screenshots/simplified" : args[0]);
        Files.createDirectories(output);
        Path fixture = Files.createTempDirectory("campusfix-screens-");
        CampusFixFrame frame = null;
        try {
            UserDirectory users = new UserDirectory();
            DemoSeeder.seedIfEmpty(openService(fixture, users, Clock.fixed(SEED_TIME, ZoneOffset.UTC)), users);
            ComplaintService service = openService(fixture, users, TEST_CLOCK);
            service.addComment(users.login("student", "demo123"), 1001, "The lab connection still drops during class.");
            service.addProgressNote(users.login("tech", "demo123"), 1001, "Checked the access point and isolated the affected switch.");
            frame = edt(() -> {
                CampusFixFrame window = new CampusFixFrame(service, users);
                window.setVisible(true);
                return window;
            });
            CampusFixFrame app = frame;
            capture(app, output, "01-login");
            login(app, "student");
            waitFor(() -> tableReady(app));
            verifyCell(app, 1002, "Priority", "CRITICAL", 0xFEE2E2, 0xB91C1C);
            verifyCell(app, 1001, "Priority", "HIGH", 0xFFEDD5, 0xC2410C);
            verifyCell(app, 1005, "Priority", "LOW", 0xDCFCE7, 0x15803D);
            verifyCell(app, 1002, "Deadline", "(overdue)", 0xFEE2E2, 0xB91C1C);
            verifyCell(app, 1001, "Deadline", "(due soon)", 0xFEF3C7, 0xA16207);
            verifyCell(app, 1005, "Deadline", "(on track)", 0xDCFCE7, 0x15803D);
            capture(app, output, "02-student-complaints");
            tab(app, "New complaint");
            edt(() -> {
                verifyColors(button(app, "Submit complaint"), 0xDBEAFE, 0x1E40AF);
                var priority = find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Severity);
                verifyColors(priority, 0xDCFCE7, 0x15803D);
                priority.setSelectedItem(Severity.HIGH);
                verifyColors(priority, 0xFFEDD5, 0xC2410C);
                return null;
            });
            capture(app, output, "03-new-complaint");
            JDialog validation = modal(app, "Submit complaint", "CampusFix");
            verifyMessage(validation, 0xFEE2E2, 0xB91C1C);
            close(validation);
            edt(() -> {
                find(app, JTextField.class, field -> labeled(field, "Title")).setText("Workshop lamp failed");
                find(app, JTextField.class, field -> labeled(field, "Location")).setText("Workshop Room 5");
                find(app, JTextArea.class, Component::isShowing)
                    .setText("The workbench lamp does not turn on.");
                return null;
            });
            click(app, "Submit complaint");
            waitFor(() -> hasTicket(app, 1007, Status.OPEN));
            verifyCell(app, 1007, "Priority", "HIGH", 0xFFEDD5, 0xC2410C);
            login(app, "admin");
            waitFor(() -> hasTicket(app, 1007, Status.OPEN));
            verifyCell(app, 1004, "Priority", "MEDIUM", 0xFEF3C7, 0xA16207);
            verifyCell(app, 1007, "Status", "OPEN", 0xFEF3C7, 0xA16207);
            capture(app, output, "04-administrator-complaints");
            edt(() -> {
                JTable table = find(app, JTable.class, Component::isShowing);
                table.getRowSorter().toggleSortOrder(1);
                table.moveColumn(4, 3);
                return null;
            });
            verifyCell(app, 1001, "Status", "IN_PROGRESS", 0xF3E8FF, 0x6B21A8);
            edt(() -> {
                find(app, JTable.class, Component::isShowing).moveColumn(3, 4);
                return null;
            });
            select(app, 1001);
            JDialog details = modal(app, "View details", "Complaint #1001");
            edt(() -> {
                verifyColors(find(details, JLabel.class, label -> "Priority: HIGH".equals(label.getText())),
                    0xFFEDD5, 0xC2410C);
                verifyColors(find(details, JLabel.class, label -> "Status: IN_PROGRESS".equals(label.getText())),
                    0xF3E8FF, 0x6B21A8);
                verifyColors(find(details, JLabel.class, label -> label.getText().endsWith("(DUE SOON)")),
                    0xFEF3C7, 0xA16207);
                return null;
            });
            capture(details, output, "05-complaint-history");
            JDialog comment = modal(details, "Add comment", "Add comment");
            edt(() -> {
                verifyColors(button(comment, "Save"), 0xDBEAFE, 0x1E40AF);
                find(comment, JTextField.class, Component::isShowing).setText("Verified the reported network issue.");
                return null;
            });
            click(comment, "Save");
            waitFor(() -> dialog("Complaint #1001") != null);
            close(edt(() -> dialog("Complaint #1001")));
            if (service.eventsFor(users.login("admin", "demo123"), 1001).stream()
                .noneMatch(event -> "Verified the reported network issue.".equals(event.getNote()))) {
                throw new AssertionError("Comment was not saved");
            }
            select(app, 1007);
            JDialog warning = modal(app, "Update status", "CampusFix");
            verifyMessage(warning, 0xFEF3C7, 0xA16207);
            close(warning);
            JDialog assignment = modal(app, "Assign technician", "Assign technician");
            edt(() -> {
                verifyColors(button(assignment, "Assign"), 0xDBEAFE, 0x1E40AF);
                verifyColors(button(assignment, "Cancel"), 0xF3F4F6, 0x374151);
                return null;
            });
            capture(assignment, output, "06-assignment");
            click(assignment, "Cancel");
            if (!edt(() -> hasTicket(app, 1007, Status.OPEN))) throw new AssertionError("Cancel changed complaint status");
            JDialog confirmedAssignment = modal(app, "Assign technician", "Assign technician");
            click(confirmedAssignment, "Assign");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            verifyCell(app, 1007, "Status", "ASSIGNED", 0xDBEAFE, 0x1E40AF);
            tab(app, "Statistics");
            edt(() -> {
                verifyColors(find(app, JLabel.class, label -> "Total: 7".equals(label.getText())),
                    0xF3F4F6, 0x374151);
                verifyColors(find(app, JLabel.class, label -> "OPEN: 3".equals(label.getText())),
                    0xFEF3C7, 0xA16207);
                return null;
            });
            capture(app, output, "07-statistics");
            login(app, "tech");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            verifyCell(app, 1007, "Status", "ASSIGNED", 0xDBEAFE, 0x1E40AF);
            capture(app, output, "08-technician-complaints");
            select(app, 1007);
            click(app, "Update status");
            waitFor(() -> hasTicket(app, 1007, Status.IN_PROGRESS));
            verifyCell(app, 1007, "Status", "IN_PROGRESS", 0xF3E8FF, 0x6B21A8);
            select(app, 1007);
            JDialog resolution = modal(app, "Update status", "Resolve complaint");
            edt(() -> {
                find(resolution, JTextField.class, Component::isShowing).setText("Replaced and tested the lamp.");
                verifyColors(button(resolution, "Resolve"), 0xDCFCE7, 0x15803D);
                return null;
            });
            click(resolution, "Resolve");
            tab(app, "Completed complaints");
            waitFor(() -> hasTicket(app, 1007, Status.RESOLVED));
            verifyCell(app, 1007, "Status", "RESOLVED", 0xDCFCE7, 0x15803D);
            verifyCell(app, 1007, "Deadline", "(met)", 0xDCFCE7, 0x15803D);
            capture(app, output, "09-completed-complaints");
            login(app, "admin");
            waitFor(() -> hasTicket(app, 1007, Status.RESOLVED));
            JMenuItem export = edt(() -> app.getJMenuBar().getMenu(0).getItem(1));
            SwingUtilities.invokeLater(export::doClick);
            waitFor(() -> dialog("Save") != null);
            Path csv = fixture.resolve("demo-export.csv");
            edt(() -> {
                JFileChooser chooser = find(dialog("Save"), JFileChooser.class, item -> true);
                chooser.setSelectedFile(csv.toFile());
                chooser.approveSelection();
                return null;
            });
            waitFor(() -> dialog("Message") != null);
            JDialog saved = edt(() -> dialog("Message"));
            verifyMessage(saved, 0xDCFCE7, 0x15803D);
            close(saved);
            if (!Files.readString(csv).contains("Workshop lamp failed")) throw new AssertionError("Missing CSV row");

            close(app);
            ComplaintService reopened = openService(fixture, users, TEST_CLOCK);
            frame = edt(() -> {
                CampusFixFrame window = new CampusFixFrame(reopened, users);
                window.setVisible(true);
                return window;
            });
            CampusFixFrame restarted = frame;
            login(restarted, "student");
            waitFor(() -> hasTicket(restarted, 1007, Status.RESOLVED));
            verifyCell(restarted, 1007, "Status", "RESOLVED", 0xDCFCE7, 0x15803D);
            if (reopened.eventsFor(users.login("student", "demo123"), 1007).size() != 4) {
                throw new AssertionError("Incomplete history after reopening");
            }
            System.out.println("PASS: Swing student submit, admin assignment and CSV export, technician resolve, offline reopen, nine captures");
            System.out.println("PASS: priority, status and deadline colors, sorted and reordered cells, selection, minimum window width, feedback dialogs");
        } finally {
            if (frame != null) close(frame);
            try (var files = Files.walk(fixture)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static ComplaintService openService(Path fixture, UserDirectory users, Clock clock) {
        return new ComplaintService(new FileTicketRepository(fixture.resolve("tickets.tsv")),
            new FileTicketEventRepository(fixture.resolve("events.tsv")), users, new WeightedPriorityScorer(), clock);
    }

    private static void verifyCell(CampusFixFrame app, int id, String heading, String text,
                                   int background, int foreground) throws Exception {
        select(app, id);
        edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            int row = table.getSelectedRow();
            int column = table.getColumnModel().getColumnIndex(heading);
            var renderer = table.getCellRenderer(row, column);
            verifyColors(table.prepareRenderer(renderer, row, column),
                table.getSelectionBackground().getRGB() & 0xFFFFFF,
                table.getSelectionForeground().getRGB() & 0xFFFFFF);
            table.clearSelection();
            JLabel cell = (JLabel) table.prepareRenderer(renderer, row, column);
            verifyColors(cell, background, foreground);
            if (!cell.getText().contains(text)) throw new AssertionError("Missing " + heading + " text: " + text);
            Dimension original = app.getSize();
            try {
                app.setSize(app.getMinimumSize());
                app.validate();
                if (cell.getPreferredSize().width > table.getCellRect(row, column, false).width) {
                    throw new AssertionError("Clipped " + heading + " at minimum window width: " + cell.getText());
                }
            } finally {
                app.setSize(original);
                app.validate();
            }
            return null;
        });
    }

    private static void verifyMessage(JDialog dialog, int background, int foreground) throws Exception {
        edt(() -> {
            verifyColors(find(dialog, JTextArea.class, Component::isShowing), background, foreground);
            return null;
        });
    }

    private static void verifyColors(Component component, int background, int foreground) {
        if (component == null || (component.getBackground().getRGB() & 0xFFFFFF) != background
            || (component.getForeground().getRGB() & 0xFFFFFF) != foreground) {
            throw new AssertionError(String.format("Expected background #%06X and foreground #%06X", background, foreground));
        }
    }

    private static boolean labeled(JTextField field, String name) {
        return field.isShowing() && name.equals(field.getAccessibleContext().getAccessibleName());
    }

    private static void login(CampusFixFrame app, String username) throws Exception {
        edt(() -> {
            if (app.getJMenuBar() != null) {
                var file = app.getJMenuBar().getMenu(0);
                file.getItem(file.getItemCount() - 1).doClick();
            }
            find(app, JTextField.class, field -> labeled(field, "Username")).setText(username);
            find(app, JPasswordField.class, Component::isShowing).setText("demo123");
            return null;
        });
        click(app, "Sign in");
    }

    private static void tab(CampusFixFrame app, String name) throws Exception {
        edt(() -> {
            JTabbedPane tabs = find(app, JTabbedPane.class, Component::isShowing);
            int index = tabs.indexOfTab(name);
            if (index < 0) throw new AssertionError("Missing tab " + name);
            tabs.setSelectedIndex(index);
            return null;
        });
    }

    private static boolean hasTicket(CampusFixFrame app, int id, Status status) {
        JTable table = find(app, JTable.class, Component::isShowing);
        if (table == null) return false;
        for (int row = 0; row < table.getRowCount(); row++) {
            if (Integer.valueOf(id).equals(table.getValueAt(row, 0))
                && status.name().equals(table.getValueAt(row, 4))) return true;
        }
        return false;
    }

    private static void select(CampusFixFrame app, int id) throws Exception {
        waitFor(() -> tableReady(app));
        edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            for (int row = 0; row < table.getRowCount(); row++) {
                if (Integer.valueOf(id).equals(table.getValueAt(row, 0))) {
                    table.setRowSelectionInterval(row, row);
                    table.scrollRectToVisible(table.getCellRect(row, 0, true));
                    return null;
                }
            }
            throw new AssertionError("Missing visible ticket " + id);
        });
    }

    private static boolean tableReady(Container root) {
        return find(root, JTable.class, table -> table.isShowing() && table.getRowCount() > 0) != null;
    }

    private static void click(Container root, String text) throws Exception {
        edt(() -> { button(root, text).doClick(); return null; });
    }

    private static AbstractButton button(Container root, String text) {
        AbstractButton button = find(root, AbstractButton.class, item -> text.equals(item.getText()));
        if (button == null || !button.isEnabled()) throw new AssertionError("Unavailable control " + text);
        return button;
    }

    private static JDialog modal(Window owner, String control, String title) throws Exception {
        AbstractButton button = edt(() -> button(owner, control));
        SwingUtilities.invokeLater(button::doClick);
        waitFor(() -> dialog(title) != null);
        return edt(() -> dialog(title));
    }

    private static JDialog dialog(String title) {
        return Arrays.stream(Window.getWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
            .filter(window -> window.isShowing() && title.equals(window.getTitle())).findFirst().orElse(null);
    }

    private static void capture(Window window, Path output, String name) throws Exception {
        BufferedImage image = edt(() -> {
            Container content = ((javax.swing.RootPaneContainer) window).getRootPane();
            BufferedImage shot = new BufferedImage(content.getWidth(), content.getHeight(), BufferedImage.TYPE_INT_RGB);
            var graphics = shot.createGraphics();
            try { content.printAll(graphics); } finally { graphics.dispose(); }
            return shot;
        });
        ImageIO.write(image, "png", output.resolve(name + ".png").toFile());
    }

    private static void close(Window window) throws Exception {
        edt(() -> { window.dispose(); return null; });
    }

    private static void waitFor(Callable<Boolean> predicate) throws Exception {
        for (int attempt = 0; attempt < 100; attempt++) {
            if (edt(predicate)) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for Swing content");
    }

    private static <T extends Component> T find(Component root, Class<T> type,
            java.util.function.Predicate<T> predicate) {
        if (type.isInstance(root) && predicate.test(type.cast(root))) return type.cast(root);
        if (root instanceof Container container) {
            for (Component child : container.getComponents()) {
                T match = find(child, type, predicate);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static <T> T edt(Callable<T> operation) throws Exception {
        FutureTask<T> task = new FutureTask<>(operation);
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }
}
