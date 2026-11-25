package com.campusfix;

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
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Callable;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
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
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "docs/screenshots/simplified" : args[0]);
        Files.createDirectories(output);
        Path fixture = Files.createTempDirectory("campusfix-screens-");
        CampusFixFrame frame = null;
        try {
            UserDirectory users = new UserDirectory();
            ComplaintService service = openService(fixture, users);
            DemoSeeder.seedIfEmpty(service, users);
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
            capture(app, output, "02-student-complaints");
            tab(app, "New complaint");
            capture(app, output, "03-new-complaint");
            JDialog validation = modal(app, "Submit complaint", "CampusFix");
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
            login(app, "admin");
            waitFor(() -> hasTicket(app, 1007, Status.OPEN));
            capture(app, output, "04-administrator-complaints");
            edt(() -> {
                JTable table = find(app, JTable.class, Component::isShowing);
                table.getRowSorter().toggleSortOrder(1);
                return null;
            });
            select(app, 1001);
            JDialog details = modal(app, "View details", "Complaint #1001");
            capture(details, output, "05-complaint-history");
            close(details);
            select(app, 1007);
            JDialog assignment = modal(app, "Assign technician", "Assign technician");
            capture(assignment, output, "06-assignment");
            click(assignment, "OK");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            tab(app, "Statistics");
            if (!edt(() -> find(app, JLabel.class, label -> label.isShowing()
                && label.getText().contains("Total: 7")) != null)) throw new AssertionError("Missing statistics");
            capture(app, output, "07-statistics");
            login(app, "tech");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            capture(app, output, "08-technician-complaints");
            select(app, 1007);
            click(app, "Update status");
            waitFor(() -> hasTicket(app, 1007, Status.IN_PROGRESS));
            select(app, 1007);
            JDialog resolution = modal(app, "Update status", "Input");
            edt(() -> {
                find(resolution, JTextField.class, Component::isShowing).setText("Replaced and tested the lamp.");
                return null;
            });
            click(resolution, "OK");
            tab(app, "Completed complaints");
            waitFor(() -> hasTicket(app, 1007, Status.RESOLVED));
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
            close(edt(() -> dialog("Message")));
            if (!Files.readString(csv).contains("Workshop lamp failed")) throw new AssertionError("Missing CSV row");

            close(app);
            ComplaintService reopened = openService(fixture, users);
            frame = edt(() -> {
                CampusFixFrame window = new CampusFixFrame(reopened, users);
                window.setVisible(true);
                return window;
            });
            CampusFixFrame restarted = frame;
            login(restarted, "student");
            waitFor(() -> hasTicket(restarted, 1007, Status.RESOLVED));
            if (reopened.eventsFor(users.login("student", "demo123"), 1007).size() != 4) {
                throw new AssertionError("Incomplete history after reopening");
            }
            System.out.println("PASS: Swing student submit, admin assignment and CSV export, technician resolve, offline reopen, nine captures");
        } finally {
            if (frame != null) close(frame);
            try (var files = Files.walk(fixture)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static ComplaintService openService(Path fixture, UserDirectory users) {
        return new ComplaintService(new FileTicketRepository(fixture.resolve("tickets.tsv")),
            new FileTicketEventRepository(fixture.resolve("events.tsv")), users, new WeightedPriorityScorer());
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
