package com.campusfix;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.persistence.FileTicketEventRepository;
import com.campusfix.persistence.FileTicketRepository;
import com.campusfix.service.ComplaintService;
import com.campusfix.service.DemoSeeder;
import com.campusfix.service.ReportingPeriod;
import com.campusfix.service.UserDirectory;
import com.campusfix.service.WeightedPriorityScorer;
import com.campusfix.ui.CampusFixFrame;
import com.campusfix.ui.ThemeVerification;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JPasswordField;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.RepaintManager;
import javax.swing.RowFilter;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.ComboPopup;
import javax.swing.table.TableRowSorter;

/** Exercises live Swing windows against a temporary store and captures their on-screen content. */
public final class CaptureScreens {
    private static final Instant SEED_TIME = Instant.parse("2026-11-30T00:00:00Z");
    private static final Clock TEST_CLOCK = Clock.fixed(SEED_TIME.plus(22, ChronoUnit.HOURS), ZoneOffset.UTC);
    private static final int TEST_PHOTO_COLOR = 0x839EAE;

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && "--verify-theme-restart".equals(args[0])) {
            verifyThemeRestart(Preferences.userRoot().node(args[1]), Path.of(args[2]));
            return;
        }
        Path output = Path.of(args.length == 0 ? "docs/screenshots/simplified" : args[0]);
        Path themeCaptures = args.length == 0 ? null : output;
        Files.createDirectories(output);
        Path fixture = Files.createTempDirectory("campusfix-screens-");
        Preferences themePreferences = Preferences.userRoot().node("campusfix-theme-test-" + UUID.randomUUID());
        CampusFixFrame frame = null;
        try {
            UserDirectory users = new UserDirectory();
            DemoSeeder.seedIfEmpty(openService(fixture, users, Clock.fixed(SEED_TIME, ZoneOffset.UTC)), users);
            ComplaintService service = openService(fixture, users, TEST_CLOCK);
            service.addComment(users.login("student", "demo123"), 1001, "The lab connection still drops during class.");
            service.addProgressNote(users.login("tech", "demo123"), 1001, "Checked the access point and isolated the affected switch.");
            frame = edt(() -> {
                ThemeVerification.usePreferences(themePreferences);
                CampusFixFrame window = new CampusFixFrame(service, users);
                window.setVisible(true);
                return window;
            });
            CampusFixFrame app = frame;
            verifyLoginTheme(app, themeCaptures);
            capture(app, output, "01-login");
            click(app, "Sign in");
            edt(() -> {
                if (find(app, JLabel.class, label -> label.isShowing()
                    && "Invalid username or password.".equals(label.getText())) == null) {
                    throw new AssertionError("Missing sign-in feedback");
                }
                return null;
            });
            login(app, "student");
            waitFor(() -> tableReady(app));
            verifyCell(app, 1002, "Priority", "CRITICAL", 0xFBEDEC, 0x913B36);
            verifyCell(app, 1001, "Priority", "HIGH", 0xFBF1ED, 0x85483B);
            verifyCell(app, 1005, "Priority", "LOW", 0xE9F3EC, 0x306343);
            verifyCell(app, 1002, "Deadline", "(overdue)", 0xFBEDEC, 0x913B36);
            verifyCell(app, 1001, "Deadline", "(due soon)", 0xF8F2DF, 0x73591E);
            verifyCell(app, 1005, "Deadline", "(on track)", null, 0x374151);
            select(app, 1001);
            verifyWorkspaceSizes(app);
            capture(app, output, "02-student-complaints");
            verifyQueueTheme(app, 1001, themeCaptures, "student");
            verifyRowMenu(app, 1001, List.of("View details", "Copy complaint ID"), "View details", "Complaint #1001");
            JDialog studentHistory = modal(app, "View details", "Complaint #1001");
            capture(studentHistory, output, "10-student-history");
            verifyTimelinePalette(studentHistory, 0xFFFFFF, 0x586170, 0x20242A);
            theme(app, "Dark");
            verifyTimelinePalette(studentHistory, 0x202328, 0xA1A7B0, 0xE5E7EB);
            theme(app, "Light");
            verifyTimelinePalette(studentHistory, 0xFFFFFF, 0x586170, 0x20242A);
            close(studentHistory);
            edt(() -> { shortcut(app.getRootPane(), "ctrl N", JComponent.WHEN_IN_FOCUSED_WINDOW); return null; });
            edt(() -> {
                verifyColors(button(app, "Submit complaint"), 0x315C85, 0xFFFFFF);
                var priority = find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Severity);
                verifyColors(priority, 0xE9F3EC, 0x306343);
                priority.setSelectedItem(Severity.HIGH);
                verifyColors(priority, 0xFBF1ED, 0x85483B);
                return null;
            });
            capture(app, output, "03-new-complaint");
            JDialog validation = modal(app, "Submit complaint", "CampusFix");
            verifyMessage(validation, 0xFBEDEC, 0x913B36);
            capture(validation, output, "12-validation");
            close(validation);
            Path photo = fixture.resolve("workbench-lamp.png");
            var image = new BufferedImage(240, 160, BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            try {
                graphics.setColor(new Color(TEST_PHOTO_COLOR));
                graphics.fillRect(0, 0, 240, 160);
                graphics.setColor(new Color(0x41515B));
                graphics.fillRect(0, 125, 240, 35);
                graphics.setColor(new Color(0x313F49));
                graphics.fillRoundRect(109, 42, 14, 89, 8, 8);
                graphics.fillRoundRect(77, 118, 79, 14, 10, 10);
                graphics.fillRoundRect(77, 34, 79, 25, 12, 12);
            } finally {
                graphics.dispose();
            }
            if (!ImageIO.write(image, "PNG", photo.toFile())) throw new AssertionError("Could not create test photograph");
            theme(app, "Dark");
            JDialog choosePhoto = modal(app, "Attach Image", "Attach a photograph");
            String photoName = photo.getFileName().toString();
            edt(() -> {
                JFileChooser chooser = find(choosePhoto, JFileChooser.class, item -> true);
                assertColor(chooser.getBackground(), 0x202328, "dark file chooser");
                chooser.setCurrentDirectory(fixture.toFile());
                return null;
            });
            waitFor(() -> find(choosePhoto, JList.class, list -> list.getModel().getSize() == 1
                && photo.toFile().equals(list.getModel().getElementAt(0))) != null);
            captureTheme(choosePhoto, themeCaptures, "theme-dark-file-chooser");
            edt(() -> {
                JFileChooser chooser = find(choosePhoto, JFileChooser.class, item -> true);
                chooser.setSelectedFile(photo.toFile());
                chooser.approveSelection();
                return null;
            });
            waitFor(() -> thumbnail(app, photoName) != null);
            verifyPhotoPreview(app, photoName, themeCaptures, "theme-dark-photo-preview");
            theme(app, "Light");
            verifyPhotoPreview(app, photoName);
            String description = """
                The lamp above bench 3 does not turn on.
                I first noticed it on Monday during the morning workshop.
                The other bench lights in Room 5 still work.
                The switch beside the lamp clicks but the bulb stays dark.
                Switching it off and on did not fix the problem.
                The bench is used for close work on small components.
                The fault makes it hard to read markings at that bench.
                The socket below the workbench still powers the soldering iron.
                There was no sparking, smoke, or unusual smell.
                The lamp is above the bench nearest the tool cabinet.
                Please check the lamp before the next practical class.
                Workshop staff can provide access to the room.
                """;
            edt(() -> {
                find(app, JTextField.class, field -> labeled(field, "Title")).setText("Workshop lamp failed");
                find(app, JTextField.class, field -> labeled(field, "Location")).setText("Workshop Room 5");
                find(app, JTextArea.class, Component::isShowing)
                    .setText(description);
                return null;
            });
            verifyDraftTheme(app, description, photoName, themeCaptures);
            capture(app, output, "17-complaint-draft");
            page(app, "My complaints");
            JDialog keepDraft = modal(app, "Sign out", "Discard draft");
            captureTheme(keepDraft, themeCaptures, "usability-discard-draft");
            click(keepDraft, "Keep editing");
            edt(() -> {
                shortcut(app.getRootPane(), "ctrl N", JComponent.WHEN_IN_FOCUSED_WINDOW);
                if (thumbnail(app, photoName) == null || find(app, JTextArea.class,
                    area -> area.isShowing() && description.equals(area.getText())) == null) {
                    throw new AssertionError("Navigation or cancelled sign-out lost the draft or its photograph");
                }
                return null;
            });
            click(app, "Submit complaint");
            waitFor(() -> hasTicket(app, 1007, Status.OPEN));
            verifyCell(app, 1007, "Priority", "HIGH", 0xFBF1ED, 0x85483B);
            capture(app, output, "13-student-open");
            select(app, 1007);
            JDialog longDetails = modal(app, "View details", "Complaint #1007");
            edt(() -> {
                JTextArea body = find(longDetails, JTextArea.class,
                    area -> area.isShowing() && description.trim().equals(area.getText()));
                if (body == null || !body.getLineWrap() || body.getHeight() <= body.getVisibleRect().height) {
                    throw new AssertionError("Long complaint description must be readable in a scrolling field");
                }
                return null;
            });
            close(longDetails);
            login(app, "admin");
            waitFor(() -> hasTicket(app, 1007, Status.OPEN));
            verifyCell(app, 1004, "Priority", "MEDIUM", 0xF8F2DF, 0x73591E);
            verifyCell(app, 1007, "Status", "OPEN", null, 0x374151);
            select(app, 1007);
            verifyWorkspaceSizes(app);
            capture(app, output, "04-administrator-complaints");
            verifyQueueTheme(app, 1007, themeCaptures, "admin");
            verifyLiveSearch(app, themeCaptures);
            verifyRowMenu(app, 1007, List.of("View details", "Copy complaint ID", "View evidence", "Assign technician"),
                "View evidence", "Photograph preview");
            verifyRowMenu(app, 1001, List.of("View details", "Copy complaint ID", "Assign technician", "Update status"),
                null, null);
            edt(() -> {
                JTable table = find(app, JTable.class, Component::isShowing);
                table.getRowSorter().toggleSortOrder(1);
                table.moveColumn(4, 3);
                return null;
            });
            verifyCell(app, 1001, "Status", "IN_PROGRESS", 0xE8EFF8, 0x315879);
            edt(() -> {
                find(app, JTable.class, Component::isShowing).moveColumn(3, 4);
                return null;
            });
            select(app, 1001);
            JDialog details = modal(app, "View details", "Complaint #1001");
            edt(() -> {
                verifyColors(find(details, JLabel.class, label -> "Priority: HIGH".equals(label.getText())),
                    0xFBF1ED, 0x85483B);
                verifyColors(find(details, JLabel.class, label -> "Status: IN_PROGRESS".equals(label.getText())),
                    0xE8EFF8, 0x315879);
                verifyColors(find(details, JLabel.class, label -> label.getText().endsWith("(DUE SOON)")),
                    0xF8F2DF, 0x73591E);
                return null;
            });
            capture(details, output, "05-complaint-history");
            JDialog comment = modal(details, "Add comment", "Add comment");
            edt(() -> {
                verifyColors(button(comment, "Save"), 0x315C85, 0xFFFFFF);
                find(comment, JTextArea.class, Component::isShowing).setText("Verified the reported network issue.");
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
            JDialog adminPhotos = modal(app, "View details", "Complaint #1007");
            verifyPhotoPreview(adminPhotos, photoName);
            close(adminPhotos);
            verifyDisabled(app, "Update status");
            theme(app, "Dark");
            verifyDisabled(app, "Update status");
            JDialog darkAssignment = modal(app, "Assign technician", "Assign technician");
            edt(() -> {
                var choices = find(darkAssignment, JComboBox.class, Component::isShowing);
                assertColor(choices.getBackground(), 0x282C32, "dark dropdown");
                assertColor(choices.getForeground(), 0xE5E7EB, "dark dropdown text");
                choices.showPopup();
                try {
                    var popup = (ComboPopup) choices.getUI().getAccessibleChild(choices, 0);
                    assertColor(popup.getList().getSelectionForeground(), 0xD9E9F8, "dark dropdown selection");
                } finally {
                    choices.hidePopup();
                }
                return null;
            });
            captureTheme(darkAssignment, themeCaptures, "theme-dark-assignment");
            click(darkAssignment, "Cancel");
            theme(app, "Light");
            JDialog assignment = modal(app, "Assign technician", "Assign technician");
            edt(() -> {
                verifyColors(button(assignment, "Assign"), 0x315C85, 0xFFFFFF);
                verifyColors(button(assignment, "Cancel"), 0xF3F4F6, 0x374151);
                return null;
            });
            capture(assignment, output, "06-assignment");
            click(assignment, "Cancel");
            if (!edt(() -> hasTicket(app, 1007, Status.OPEN))) throw new AssertionError("Cancel changed complaint status");
            JDialog confirmedAssignment = modal(app, "Assign technician", "Assign technician");
            click(confirmedAssignment, "Assign");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            verifyCell(app, 1007, "Status", "ASSIGNED", 0xEEF2F6, 0x435B72);
            page(app, "Statistics");
            waitFor(() -> statistic(app, "Total complaints", "7") && statistic(app, "Active", "6")
                && statistic(app, "Resolved", "1") && statistic(app, "Average student rating", "N/A"));
            capture(app, output, "07-statistics");
            JComboBox<?> reportingPeriod = edt(() -> find(app, JComboBox.class, combo ->
                combo.isShowing() && combo.getSelectedItem() instanceof ReportingPeriod));
            edt(() -> {
                reportingPeriod.setSelectedItem(ReportingPeriod.LAST_90_DAYS);
                reportingPeriod.setSelectedItem(ReportingPeriod.LAST_7_DAYS);
                return null;
            });
            waitFor(() -> statistic(app, "Total complaints", "7") && find(app, JLabel.class,
                label -> label.isShowing() && "Complaints created 2026-11-24 to 2026-11-30".equals(label.getText())) != null);
            Dimension statisticsSize = edt(app::getSize);
            theme(app, "Dark");
            edt(() -> {
                app.setSize(app.getMinimumSize());
                app.validate();
                return null;
            });
            verifyStatisticsChart(app, 0x527FA8);
            captureTheme(app, themeCaptures, "theme-dark-statistics");
            theme(app, "Light");
            verifyStatisticsChart(app, 0x315C85);
            edt(() -> {
                app.setSize(statisticsSize);
                return null;
            });
            login(app, "tech2");
            waitFor(() -> tableReady(app));
            page(app, "Completed complaints");
            waitFor(() -> find(app, JLabel.class,
                label -> label.isShowing() && "No completed complaints yet.".equals(label.getText())) != null);
            capture(app, output, "15-empty-queue");
            theme(app, "Dark");
            edt(() -> {
                JLabel empty = find(app, JLabel.class, label -> "No completed complaints yet.".equals(label.getText()));
                verifyColors(empty, 0x202328, 0xA1A7B0);
                return null;
            });
            theme(app, "Light");
            login(app, "tech");
            waitFor(() -> hasTicket(app, 1007, Status.ASSIGNED));
            verifyCell(app, 1007, "Status", "ASSIGNED", 0xEEF2F6, 0x435B72);
            select(app, 1007);
            verifyWorkspaceSizes(app);
            capture(app, output, "08-technician-complaints");
            verifyQueueTheme(app, 1007, themeCaptures, "technician");
            verifyRowMenu(app, 1007, List.of("View details", "Copy complaint ID", "View evidence", "Update status"),
                null, null);
            click(app, "Start work");
            waitFor(() -> hasTicket(app, 1007, Status.IN_PROGRESS));
            verifyCell(app, 1007, "Status", "IN_PROGRESS", 0xE8EFF8, 0x315879);
            select(app, 1007);
            capture(app, output, "14-technician-in-progress");
            theme(app, "Dark");
            JDialog darkDetails = modal(app, "View details", "Complaint #1007");
            verifyPhotoPreview(darkDetails, photoName);
            captureTheme(darkDetails, themeCaptures, "theme-dark-details");
            close(darkDetails);
            theme(app, "Light");
            JDialog workDetails = modal(app, "View details", "Complaint #1007");
            verifyPhotoPreview(workDetails, photoName);
            JDialog progress = modal(workDetails, "Add progress note", "Add progress note");
            edt(() -> {
                find(progress, JTextArea.class, Component::isShowing).setText("Checked the switch and wiring.");
                return null;
            });
            click(progress, "Save");
            waitFor(() -> dialog("Complaint #1007") != null);
            close(edt(() -> dialog("Complaint #1007")));
            JDialog resolution = modal(app, "Resolve complaint", "Resolve complaint");
            Path repairPhoto = fixture.resolve("repaired-lamp.png");
            var repairedGraphics = image.createGraphics();
            try {
                repairedGraphics.setColor(new Color(0xC0AA72));
                repairedGraphics.fillPolygon(new int[] {86, 148, 174, 61}, new int[] {57, 57, 122, 122}, 4);
                repairedGraphics.setColor(new Color(0xF9DF96));
                repairedGraphics.fillRoundRect(81, 49, 71, 12, 8, 8);
            } finally {
                repairedGraphics.dispose();
            }
            if (!ImageIO.write(image, "PNG", repairPhoto.toFile())) {
                throw new AssertionError("Could not create the repair evidence fixture");
            }
            Path removedPhoto = fixture.resolve("extra-repair-photo.png");
            ImageIO.write(new BufferedImage(1600, 900, BufferedImage.TYPE_INT_RGB), "PNG", removedPhoto.toFile());
            chooseRepairPhoto(resolution, "Attach Image", repairPhoto);
            chooseRepairPhoto(resolution, "Attach Another Image", removedPhoto);
            verifyPhotoGallery(resolution, repairPhoto.getFileName().toString(), removedPhoto.getFileName().toString(),
                themeCaptures);
            edt(() -> {
                find(resolution, AbstractButton.class, item -> ("Remove " + removedPhoto.getFileName())
                    .equals(item.getAccessibleContext().getAccessibleName())).doClick();
                if (thumbnail(resolution, removedPhoto.getFileName().toString()) != null) {
                    throw new AssertionError("Removed repair image still appears in the resolution form");
                }
                find(resolution, JTextArea.class, area -> "Resolution note (at least 10 characters)"
                    .equals(area.getAccessibleContext().getAccessibleName())).setText("Replaced and tested the lamp.");
                find(resolution, JTextArea.class, area -> "Repair note (optional)"
                    .equals(area.getAccessibleContext().getAccessibleName())).setText("Tested the new lamp under load.");
                verifyColors(button(resolution, "Resolve"), 0x315C85, 0xFFFFFF);
                return null;
            });
            String repairPhotoName = repairPhoto.getFileName().toString();
            verifyPhotoPreview(resolution, repairPhotoName);
            JDialog discardResolution = shortcutDialog(resolution.getRootPane(), "ESCAPE",
                JComponent.WHEN_IN_FOCUSED_WINDOW, "Discard resolution draft");
            click(discardResolution, "Keep editing");
            capture(resolution, output, "11-resolution-note");
            click(resolution, "Resolve");
            waitFor(() -> !resolution.isShowing() && !hasTicket(app, 1007, Status.IN_PROGRESS));
            page(app, "Completed complaints");
            waitFor(() -> hasTicket(app, 1007, Status.RESOLVED));
            verifyCell(app, 1007, "Status", "RESOLVED", 0xE9F3EC, 0x306343);
            verifyCell(app, 1007, "Deadline", "(met)", 0xE9F3EC, 0x306343);
            verifyRowMenu(app, 1007, List.of("View details", "Copy complaint ID", "View evidence"), null, null);
            capture(app, output, "09-completed-complaints");
            login(app, "admin");
            waitFor(() -> hasTicket(app, 1007, Status.RESOLVED));
            verifyComplaintExports(app, fixture, themeCaptures);

            close(app);
            Files.delete(photo);
            Files.delete(repairPhoto);
            ComplaintService reopened = openService(fixture, users, TEST_CLOCK);
            frame = edt(() -> {
                CampusFixFrame window = new CampusFixFrame(reopened, users);
                window.setVisible(true);
                return window;
            });
            CampusFixFrame restarted = frame;
            login(restarted, "student");
            waitFor(() -> hasTicket(restarted, 1007, Status.RESOLVED));
            verifyCell(restarted, 1007, "Status", "RESOLVED", 0xE9F3EC, 0x306343);
            if (reopened.eventsFor(users.login("student", "demo123"), 1007).size() != 5) {
                throw new AssertionError("Incomplete history after reopening");
            }
            select(restarted, 1007);
            JDialog reopenedPhotos = modal(restarted, "View details", "Complaint #1007");
            verifyPhotoPreview(reopenedPhotos, photoName);
            verifyPhotoPreview(reopenedPhotos, repairPhotoName);
            edt(() -> {
                if (find(reopenedPhotos, JLabel.class, label -> "Original Complaint Evidence (Before repair)"
                    .equals(label.getText())) == null
                    || find(reopenedPhotos, JLabel.class, label -> "Repair Evidence (After repair)"
                    .equals(label.getText())) == null
                    || find(reopenedPhotos, JLabel.class, label -> label.getText().startsWith("Completed ")) == null
                    || find(reopenedPhotos, JTextArea.class,
                        area -> "Repair note: Tested the new lamp under load.".equals(area.getText())) == null
                    || thumbnail(reopenedPhotos, removedPhoto.getFileName().toString()) != null) {
                    throw new AssertionError("Complaint details did not show the saved before-and-after evidence");
                }
                return null;
            });
            capture(reopenedPhotos, output, "16-resolved-evidence");
            close(reopenedPhotos);
            verifyMissingEvidence(restarted, reopened, users, fixture, themeCaptures);
            verifyDuplicateSubmission(restarted, reopened, users, fixture, themeCaptures);
            verifyResolutionFeedback(restarted, 1007, themeCaptures);
            theme(restarted, "Dark");
            Rectangle expectedWorkspace = savePlacement(restarted, themePreferences);
            themePreferences.flush();
            launchThemeRestart(themePreferences, fixture);
            System.out.println("PASS: Swing student submit, admin assignment and CSV export, technician resolve, offline reopen, seventeen workflow captures");
            System.out.println("PASS: priority, status and deadline colors, sorted and reordered cells, selection, minimum window width, empty queues, wrapped descriptions, feedback dialogs");
            System.out.println("PASS: Swing photo chooser, student/admin/technician previews, and preview after reopen");
            System.out.println("PASS: Swing repair note, photo selection and removal, and before-and-after details after reopen");
            System.out.println("PASS: light/dark login and three dashboards, draft/photo and table state preservation, dark dialogs, restart preference");
            System.out.println("PASS: live combined search, popup role/state and row targeting, shortcuts, draft confirmation, "
                + "large and missing photos, and window placement " + expectedWorkspace);
        } finally {
            if (frame != null) close(frame);
            themePreferences.removeNode();
            try (var files = Files.walk(fixture)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void verifyComplaintExports(CampusFixFrame app, Path fixture, Path output) throws Exception {
        edt(() -> {
            JComboBox<?> filter = find(app, JComboBox.class, combo -> "Filter by status"
                .equals(combo.getAccessibleContext().getAccessibleName()));
            filter.setSelectedItem("RESOLVED");
            return null;
        });
        waitFor(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            return table != null && table.getRowCount() == 2 && hasTicket(app, 1007, "RESOLVED");
        });

        Path csv = fixture.resolve("demo-export.csv");
        chooseComplaintCsv(app, "All complaints", fixture.resolve("demo-export"));
        waitFor(() -> dialog("Message") != null);
        JDialog saved = edt(() -> dialog("Message"));
        verifyMessage(saved, 0xE9F3EC, 0x306343);
        close(saved);
        String all = Files.readString(csv);
        if (!all.contains("Workshop lamp failed") || !all.contains("\"1001\"")) {
            throw new AssertionError("All complaints must include rows outside the current status filter");
        }

        theme(app, "Dark");
        edt(() -> {
            find(app, JTextField.class, field -> labeled(field, "Search")).setText("Workshop");
            return null;
        });
        waitFor(() -> shown(app, "1 complaint shown"));
        chooseComplaintCsv(app, "Filtered complaints", csv);
        waitFor(() -> dialog("Confirm overwrite") != null);
        captureTheme(edt(() -> dialog("Confirm overwrite")), output, "usability-overwrite");
        clickOverwrite("Cancel");
        if (!all.equals(Files.readString(csv))) throw new AssertionError("Declined overwrite changed the CSV");
        chooseComplaintCsv(app, "Filtered complaints", csv);
        clickOverwrite("Replace file");
        waitFor(() -> dialog("Message") != null);
        close(edt(() -> dialog("Message")));
        String filtered = Files.readString(csv);
        if (!filtered.contains("Workshop lamp failed") || filtered.contains("\"1001\"")
            || filtered.contains("\"1006\"")) {
            throw new AssertionError("Filtered export did not use both search and status");
        }

        edt(() -> {
            find(app, JTextField.class, field -> labeled(field, "Search")).setText("");
            return null;
        });
        waitFor(() -> shown(app, "2 complaints shown"));
        edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            table.getRowSorter().toggleSortOrder(0);
            table.getRowSorter().toggleSortOrder(0);
            table.setRowSelectionInterval(0, 1);
            return null;
        });
        Path selected = fixture.resolve("selected-export.csv");
        chooseComplaintCsv(app, "Selected complaints", selected);
        waitFor(() -> dialog("Message") != null);
        close(edt(() -> dialog("Message")));
        String selection = Files.readString(selected);
        if (!selection.contains("\r\n\"1007\",") || !selection.contains("\r\n\"1006\",")
            || selection.indexOf("\r\n\"1007\",") > selection.indexOf("\r\n\"1006\",")) {
            throw new AssertionError("Selected complaints must export in the table's sort order");
        }
        Path invalid = fixture.resolve("missing-folder").resolve("invalid.csv");
        chooseComplaintCsv(app, "Filtered complaints", invalid);
        waitFor(() -> dialog("CampusFix") != null);
        JDialog failure = edt(() -> dialog("CampusFix"));
        edt(() -> {
            if (find(failure, JTextArea.class, text -> text.getText().contains("Could not save invalid.csv")) == null
                || dialog("Message") != null) {
                throw new AssertionError("A failed write must display a failure and suppress the success message");
            }
            return null;
        });
        close(failure);
        theme(app, "Light");
    }

    private static void verifyLiveSearch(CampusFixFrame app, Path output) throws Exception {
        JTextField search = edt(() -> find(app, JTextField.class, field -> labeled(field, "Search")));
        JComboBox<?> status = edt(() -> find(app, JComboBox.class, combo -> "Filter by status"
            .equals(combo.getAccessibleContext().getAccessibleName())));
        AbstractButton export = edt(() -> button(app, "Export CSV…"));
        edt(() -> {
            status.setSelectedItem("OPEN");
            search.setText("wORkshop room");
            if (export.isEnabled()) {
                throw new AssertionError("Export must wait for the current filters");
            }
            shortcut(app.getRootPane(), "ctrl F", JComponent.WHEN_IN_FOCUSED_WINDOW);
            if (!"wORkshop room".equals(search.getSelectedText())) throw new AssertionError("Ctrl+F did not select search");
            return null;
        });
        waitFor(() -> hasTicket(app, 1007, Status.OPEN) && shown(app, "1 complaint shown")
            && export.isEnabled());
        select(app, 1007);
        var previousFilter = edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            table.getRowSorter().toggleSortOrder(1);
            var filter = ((TableRowSorter<?>) table.getRowSorter()).getRowFilter();
            shortcut(app.getRootPane(), "F5", JComponent.WHEN_IN_FOCUSED_WINDOW);
            return filter;
        });
        waitFor(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            return table != null && ((TableRowSorter<?>) table.getRowSorter()).getRowFilter() != previousFilter
                && shown(app, "1 complaint shown");
        });
        theme(app, "Dark");
        captureTheme(app, output, "usability-filtered");
        edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            if (!"OPEN".equals(status.getSelectedItem()) || !"wORkshop room".equals(search.getText())
                || table == null || table.getSelectedRow() != 0 || table.getRowCount() != 1
                || table.getRowSorter().getSortKeys().isEmpty() || !Integer.valueOf(1007).equals(table.getValueAt(0, 0))) {
                throw new AssertionError("Refresh or theme switch changed the active search, sort, or selected complaint");
            }
            return null;
        });
        JDialog details = shortcutDialog(edt(() -> find(app, JTable.class, Component::isShowing)), "ENTER",
            JComponent.WHEN_FOCUSED, "Complaint #1007");
        close(details);
        edt(() -> { status.setSelectedItem("RESOLVED"); return null; });
        waitFor(() -> shown(app, "No complaints match these filters.") && shown(app, "0 complaints shown"));
        click(app, "Clear filters");
        waitFor(() -> shown(app, "7 complaints shown"));
        edt(() -> {
            if (!search.getText().isEmpty() || status.getSelectedIndex() != 0) {
                throw new AssertionError("Clear filters did not reset both inputs");
            }
            return null;
        });
        theme(app, "Light");
    }

    private static boolean shown(Window window, String text) {
        return find(window, JLabel.class, label -> label.isShowing() && text.equals(label.getText())) != null;
    }

    private static void verifyDisabled(Window window, String text) throws Exception {
        edt(() -> {
            AbstractButton control = find(window, AbstractButton.class, item -> item.isShowing() && text.equals(item.getText()));
            if (control == null || control.isEnabled()) throw new AssertionError("Expected disabled " + text);
            return null;
        });
    }

    private static void verifyRowMenu(CampusFixFrame app, int id, List<String> labels, String open, String title)
            throws Exception {
        JMenuItem action = edt(() -> {
            JTable table = find(app, JTable.class, Component::isShowing);
            int idColumn = table.convertColumnIndexToView(0);
            int target = -1;
            for (int row = 0; row < table.getRowCount(); row++) {
                if (Integer.valueOf(id).equals(table.getValueAt(row, idColumn))) target = row;
            }
            if (target < 0) throw new AssertionError("Missing context menu target");
            if (table.getRowCount() > 1) {
                int other = (target + 1) % table.getRowCount();
                table.setRowSelectionInterval(other, other);
            }
            Rectangle cell = table.getCellRect(target, idColumn, true);
            table.scrollRectToVisible(cell);
            table.dispatchEvent(new MouseEvent(table, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(),
                0, cell.x + cell.width / 2, cell.y + cell.height / 2, 1, true, MouseEvent.BUTTON3));
            var selectedPath = MenuSelectionManager.defaultManager().getSelectedPath();
            if (table.getSelectedRow() != target || table.getSelectedRowCount() != 1 || selectedPath.length == 0
                || !(selectedPath[0] instanceof JPopupMenu popup)) {
                throw new AssertionError("Right-click did not select the targeted view row");
            }
            var items = Arrays.stream(popup.getComponents()).map(JMenuItem.class::cast).toList();
            if (!items.stream().map(JMenuItem::getText).toList().equals(labels)) {
                throw new AssertionError("Unexpected row actions for complaint " + id);
            }
            popup.setVisible(false);
            return items.stream().filter(item -> item.getText().equals(open)).findFirst().orElse(null);
        });
        if (open == null) return;
        if (action == null) throw new AssertionError("Missing row menu action " + open);
        SwingUtilities.invokeLater(action::doClick);
        waitFor(() -> dialog(title) != null);
        JDialog opened = edt(() -> dialog(title));
        if ("Photograph preview".equals(title)) {
            edt(() -> {
                if (!shown(opened, "Before repair") || !shown(opened, "workbench-lamp.png")) {
                    throw new AssertionError("Evidence action opened the wrong complaint");
                }
                shortcut(opened.getRootPane(), "ESCAPE", JComponent.WHEN_IN_FOCUSED_WINDOW);
                return null;
            });
            waitFor(() -> !opened.isShowing());
        } else {
            close(opened);
        }
    }

    private static void verifyPhotoGallery(JDialog form, String first, String second, Path output) throws Exception {
        SwingUtilities.invokeLater(edt(() -> thumbnail(form, first))::doClick);
        waitFor(() -> dialog("Photograph preview") != null);
        JDialog gallery = edt(() -> dialog("Photograph preview"));
        edt(() -> {
            if (!shown(gallery, first) || !shown(gallery, "1 / 2")) throw new AssertionError("Wrong first photograph");
            shortcut(gallery.getRootPane(), "alt RIGHT", JComponent.WHEN_IN_FOCUSED_WINDOW);
            if (!shown(gallery, second) || !shown(gallery, "2 / 2")) throw new AssertionError("Gallery did not advance");
            var fitted = find(gallery, JLabel.class, label -> label.getIcon() != null).getIcon();
            if (fitted.getIconWidth() >= 1600
                || Math.abs(fitted.getIconWidth() * 900 - fitted.getIconHeight() * 1600) > 1600) {
                throw new AssertionError("Large photograph was not fitted proportionally");
            }
            return null;
        });
        captureTheme(gallery, output, "usability-large-photo");
        click(gallery, "Full preview");
        waitFor(() -> {
            var image = find(gallery, JLabel.class, label -> label.getIcon() != null);
            return image != null && image.getIcon().getIconWidth() == 1600 && image.getIcon().getIconHeight() == 900
                && find(gallery, JScrollPane.class, Component::isShowing).getHorizontalScrollBar().isVisible();
        });
        click(gallery, "Previous");
        edt(() -> {
            if (!shown(gallery, first)) throw new AssertionError("Gallery did not move back");
            shortcut(gallery.getRootPane(), "ESCAPE", JComponent.WHEN_IN_FOCUSED_WINDOW);
            return null;
        });
        waitFor(() -> !gallery.isShowing());
    }

    private static void verifyMissingEvidence(CampusFixFrame app, ComplaintService service, UserDirectory users,
                                              Path fixture, Path output) throws Exception {
        var original = service.get(users.login("student", "demo123"), 1007).getAttachments().get(0);
        Files.delete(fixture.resolve("attachments").resolve(original.relativePath()));
        select(app, 1007);
        JDialog details = modal(app, "View details", "Complaint #1007");
        SwingUtilities.invokeLater(edt(() -> button(details, "Unavailable"))::doClick);
        waitFor(() -> dialog("Photograph preview") != null);
        JDialog preview = edt(() -> dialog("Photograph preview"));
        waitFor(() -> shown(preview, "Photograph unavailable") && shown(preview, original.originalFilename()));
        captureTheme(preview, output, "usability-missing-photo");
        close(preview);
        close(details);
    }

    private static JDialog shortcutDialog(JComponent target, String key, int scope, String title) throws Exception {
        SwingUtilities.invokeLater(() -> shortcut(target, key, scope));
        waitFor(() -> dialog(title) != null);
        return edt(() -> dialog(title));
    }

    private static void shortcut(JComponent target, String key, int scope) {
        KeyStroke stroke = KeyStroke.getKeyStroke(key);
        Object binding = target.getInputMap(scope).get(stroke);
        if (binding == null || !SwingUtilities.notifyAction(target.getActionMap().get(binding), stroke,
                new java.awt.event.KeyEvent(target, java.awt.event.KeyEvent.KEY_PRESSED, System.currentTimeMillis(),
                    stroke.getModifiers(), stroke.getKeyCode(), java.awt.event.KeyEvent.CHAR_UNDEFINED),
                target, stroke.getModifiers())) {
            throw new AssertionError("Unavailable shortcut " + key);
        }
    }

    private static void chooseComplaintCsv(CampusFixFrame app, String scope, Path file) throws Exception {
        JDialog options = modal(app, "Export CSV…", "Export CSV");
        SwingUtilities.invokeLater(edt(() -> button(options, scope))::doClick);
        waitFor(() -> dialog("Save") != null);
        edt(() -> {
            JFileChooser chooser = find(dialog("Save"), JFileChooser.class, item -> true);
            String expected = "CampusFix_Complaints_" + LocalDate.now() + ".csv";
            if (!expected.equals(chooser.getSelectedFile().getName())) {
                throw new AssertionError("Expected the current date in the suggested CSV filename");
            }
            chooser.setSelectedFile(file.toFile());
            chooser.approveSelection();
            return null;
        });
    }

    private static void clickOverwrite(String choice) throws Exception {
        waitFor(() -> dialog("Confirm overwrite") != null);
        click(edt(() -> dialog("Confirm overwrite")), choice);
    }

    private static void verifyResolutionFeedback(CampusFixFrame app, int id, Path output) throws Exception {
        String title = "Complaint #" + id;
        select(app, id);
        JDialog details = modal(app, "View details", title);
        JDialog feedback = modal(details, "Confirm Resolution", "Resolution feedback");
        captureTheme(feedback, output, "usability-feedback");
        edt(() -> {
            find(feedback, JComboBox.class, box -> box.getItemCount() == 5).setSelectedItem(4);
            find(feedback, JTextArea.class, Component::isShowing).setText("The lamp worked during testing.");
            return null;
        });
        click(feedback, "Confirm Resolution");
        waitFor(() -> dialog(title) != null);
        details = edt(() -> dialog(title));
        JDialog confirmed = details;
        edt(() -> {
            if (find(confirmed, AbstractButton.class, item -> "Confirm Resolution".equals(item.getText())) != null) {
                throw new AssertionError("Confirmation is still offered for a reviewed resolution");
            }
            return null;
        });
        JDialog cancelReopen = modal(details, "Reopen Complaint", "Reopen Complaint");
        captureTheme(cancelReopen, output, "usability-reopen");
        click(cancelReopen, "Cancel");
        waitFor(() -> hasTicket(app, id, Status.RESOLVED));
        JDialog review = modal(app, "View details", title);
        JDialog reopen = modal(review, "Reopen Complaint", "Reopen Complaint");
        edt(() -> {
            find(reopen, JTextArea.class, Component::isShowing).setText("The lamp started flickering again.");
            return null;
        });
        click(reopen, "Reopen Complaint");
        String status = "ASSIGNED (Reopened)";
        waitFor(() -> hasTicket(app, id, status));
        login(app, "admin");
        waitFor(() -> hasTicket(app, id, status));
        select(app, id);
        JDialog adminDetails = modal(app, "View details", title);
        edt(() -> {
            boolean rated = find(adminDetails, JTextArea.class,
                area -> "Rating 4 / 5\nThe lamp worked during testing.".equals(area.getText())) != null;
            boolean reopened = find(adminDetails, JTextArea.class,
                area -> "Reason: The lamp started flickering again.".equals(area.getText())) != null;
            if (!rated || !reopened
                || find(adminDetails, JLabel.class, label -> label.getText().contains(status)) == null) {
                throw new AssertionError("Administrator details omitted the rating, comment, reason, or reopened status");
            }
            return null;
        });
        close(adminDetails);
        login(app, "student");
        waitFor(() -> hasTicket(app, id, status));
        System.out.println("PASS: Swing resolution feedback, reopening, and administrator review");
    }

    private static void verifyTimelinePalette(JDialog details, int background, int muted, int ink) throws Exception {
        edt(() -> {
            var timeline = find(details, JScrollPane.class, scroll ->
                "Complaint activity timeline".equals(scroll.getAccessibleContext().getAccessibleName()));
            var heading = find(timeline, JLabel.class, label -> "Progress note added".equals(label.getText()));
            var metadata = find(timeline, JLabel.class, label -> "30 Nov 2026 22:00:00  ·  Technician".equals(label.getText()));
            var note = find(timeline, JTextArea.class, area -> area.getText().startsWith("Checked the access point"));
            if (heading == null || metadata == null || note == null) {
                throw new AssertionError("Timeline must show the progress note and its timestamp and role");
            }
            if (heading.getVisibleRect().isEmpty()) {
                throw new AssertionError("Newest recorded progress note must be visible when the timeline opens");
            }
            assertColor(timeline.getViewport().getView().getBackground(), background, "timeline background");
            assertColor(metadata.getForeground(), muted, "timeline metadata");
            assertColor(note.getForeground(), ink, "timeline description");
            return null;
        });
    }

    private static void chooseRepairPhoto(JDialog resolution, String button, Path photo) throws Exception {
        JDialog dialog = modal(resolution, button, "Attach a photograph");
        edt(() -> {
            JFileChooser chooser = find(dialog, JFileChooser.class, item -> true);
            chooser.setSelectedFile(photo.toFile());
            chooser.approveSelection();
            return null;
        });
        waitFor(() -> thumbnail(resolution, photo.getFileName().toString()) != null);
    }

    private static void verifyDuplicateSubmission(CampusFixFrame app, ComplaintService service,
                                                  UserDirectory users, Path fixture, Path output) throws Exception {
        var student = users.login("student", "demo123");
        var privateTicket = service.get(users.login("student2", "demo123"), 1003);
        var ownTicket = service.get(student, 1001);
        Path photo = fixture.resolve("duplicate-draft.png");
        ImageIO.write(new BufferedImage(24, 16, BufferedImage.TYPE_INT_RGB), "PNG", photo.toFile());
        page(app, "New complaint");
        JDialog chooserDialog = modal(app, "Attach Image", "Attach a photograph");
        edt(() -> {
            JFileChooser chooser = find(chooserDialog, JFileChooser.class, item -> true);
            chooser.setSelectedFile(photo.toFile());
            chooser.approveSelection();
            return null;
        });
        String photoName = photo.getFileName().toString();
        waitFor(() -> thumbnail(app, photoName) != null);
        setDraft(app, privateTicket);
        JDialog privateWarning = modal(app, "Submit complaint", "Potential duplicate complaint");
        captureTheme(privateWarning, output, "usability-duplicate");
        edt(() -> {
            String summary = find(privateWarning, JTextArea.class, Component::isShowing).getText();
            if (!summary.contains("ASSIGNED") || summary.contains("1003") || summary.contains(privateTicket.getTitle())
                || summary.contains(privateTicket.getDescription()) || summary.contains(privateTicket.getLocation())
                || summary.contains(privateTicket.getCategory().name())
                || find(privateWarning, AbstractButton.class, item -> "View Complaint".equals(item.getText())) != null) {
                throw new AssertionError("Cross-student duplicate warning exposed restricted details");
            }
            return null;
        });
        click(privateWarning, "Cancel Submission");
        edt(() -> {
            if (!privateTicket.getTitle().equals(find(app, JTextField.class, field -> labeled(field, "Title")).getText())
                || !privateTicket.getLocation().equals(find(app, JTextField.class, field -> labeled(field, "Location")).getText())
                || !privateTicket.getDescription().equals(find(app, JTextArea.class, Component::isShowing).getText())
                || find(app, JComboBox.class, combo -> combo.getSelectedItem() == privateTicket.getCategory()) == null
                || find(app, JComboBox.class, combo -> combo.getSelectedItem() == privateTicket.getSeverity()) == null
                || thumbnail(app, photoName) == null) {
                throw new AssertionError("Cancelling a duplicate warning changed the draft");
            }
            return null;
        });
        if (service.all().size() != 7 || Files.exists(fixture.resolve("attachments").resolve("1008"))) {
            throw new AssertionError("Cancelling wrote a ticket or attachment directory");
        }

        setDraft(app, ownTicket);
        JDialog ownWarning = modal(app, "Submit complaint", "Potential duplicate complaint");
        edt(() -> {
            String summary = find(ownWarning, JTextArea.class, Component::isShowing).getText();
            if (!summary.contains("#1001") || !summary.contains(ownTicket.getLocation())
                || !summary.contains(ownTicket.getCategory().name()) || !summary.contains("IN PROGRESS")) {
                throw new AssertionError("Owner duplicate warning omitted the authorized reference or issue details");
            }
            return null;
        });
        JDialog details = modal(ownWarning, "View Complaint", "Complaint #1001");
        close(details);
        JDialog retryWarning = modal(app, "Submit complaint", "Potential duplicate complaint");
        click(retryWarning, "Continue Anyway");
        waitFor(() -> hasTicket(app, 1008, Status.OPEN));
        var attachment = service.get(student, 1008).getAttachments().get(0);
        if (Files.mismatch(photo, fixture.resolve("attachments").resolve(attachment.relativePath())) != -1) {
            throw new AssertionError("Continue Anyway did not save the selected draft photo");
        }
        System.out.println("PASS: Swing duplicate warning privacy, draft preservation, authorized view, and continuation");
    }

    private static void setDraft(CampusFixFrame app, Complaint ticket) throws Exception {
        edt(() -> {
            find(app, JTextField.class, field -> labeled(field, "Title")).setText(ticket.getTitle());
            find(app, JTextField.class, field -> labeled(field, "Location")).setText(ticket.getLocation());
            find(app, JTextArea.class, Component::isShowing).setText(ticket.getDescription());
            find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Category)
                .setSelectedItem(ticket.getCategory());
            find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Severity)
                .setSelectedItem(ticket.getSeverity());
            return null;
        });
    }

    private static ComplaintService openService(Path fixture, UserDirectory users, Clock clock) {
        return new ComplaintService(new FileTicketRepository(fixture.resolve("tickets.tsv")),
            new FileTicketEventRepository(fixture.resolve("events.tsv")), users, new WeightedPriorityScorer(), clock,
            fixture.resolve("attachments"));
    }

    private static void verifyLoginTheme(CampusFixFrame app, Path output) throws Exception {
        JTextField username = edt(() -> find(app, JTextField.class, field -> labeled(field, "Username")));
        edt(() -> {
            if (!"Light".equals(themeSelector(app).getSelectedItem())) throw new AssertionError("Expected light default");
            username.setText("student");
            return null;
        });
        theme(app, "Dark");
        edt(() -> {
            verifyColors(username, 0x282C32, 0xE5E7EB);
            if (!username.isShowing() || !"student".equals(username.getText())) {
                throw new AssertionError("Theme change reset login input");
            }
            return null;
        });
        captureTheme(app, output, "theme-dark-login");
        theme(app, "Light");
        edt(() -> {
            username.setText("");
            verifyColors(username, 0xFFFFFF, 0x20242A);
            return null;
        });
    }

    private static void verifyQueueTheme(CampusFixFrame app, int id, Path output, String role) throws Exception {
        JTable table = edt(() -> find(app, JTable.class, Component::isShowing));
        theme(app, "Dark");
        captureTheme(app, output, "theme-dark-" + role);
        edt(() -> {
            var sorter = (TableRowSorter<?>) table.getRowSorter();
            var filter = RowFilter.regexFilter("^" + id + "$", 0);
            sorter.setRowFilter(filter);
            sorter.toggleSortOrder(1);
            var sorts = sorter.getSortKeys();
            table.setRowSelectionInterval(0, 0);
            assertColor(table.getTableHeader().getBackground(), 0x181A1E, "dark table header");
            verifyColors(table.prepareRenderer(table.getCellRenderer(0, 3), 0, 3), 0x344C63, 0xD9E9F8);

            themeSelector(app).setSelectedItem("Light");
            if (!table.isShowing() || sorter != table.getRowSorter() || sorter.getRowFilter() != filter
                || !sorter.getSortKeys().equals(sorts) || table.getRowCount() != 1 || table.getSelectedRow() != 0
                || !Integer.valueOf(id).equals(table.getValueAt(0, 0))) {
                throw new AssertionError("Theme change reset the queue, selection, sort, or filter for " + role);
            }
            verifyColors(table.prepareRenderer(table.getCellRenderer(0, 3), 0, 3), 0xDFEAF4, 0x315C85);
            sorter.setRowFilter(null);
            sorter.setSortKeys(null);
            return null;
        });
        select(app, id);
    }

    private static void verifyDraftTheme(CampusFixFrame app, String description, String name, Path output)
            throws Exception {
        AbstractButton photo = edt(() -> thumbnail(app, name));
        var icon = edt(photo::getIcon);
        var category = edt(() -> find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Category));
        Object originalCategory = edt(category::getSelectedItem);
        edt(() -> { category.setSelectedItem(Category.PLUMBING); return null; });
        captureTheme(app, output, "theme-light-draft");
        theme(app, "Dark");
        edt(() -> {
            var title = find(app, JTextField.class, field -> labeled(field, "Title"));
            var location = find(app, JTextField.class, field -> labeled(field, "Location"));
            var priority = find(app, JComboBox.class, combo -> combo.getSelectedItem() instanceof Severity);
            var body = find(app, JTextArea.class, Component::isShowing);
            if (!"Workshop lamp failed".equals(title.getText()) || !"Workshop Room 5".equals(location.getText())
                || !description.equals(body.getText()) || category.getSelectedItem() != Category.PLUMBING
                || priority.getSelectedItem() != Severity.HIGH || thumbnail(app, name) != photo || photo.getIcon() != icon) {
                throw new AssertionError("Theme change reset the complaint draft");
            }
            verifyColors(body, 0x282C32, 0xE5E7EB);
            verifyColors(priority, 0x3D2B29, 0xF4A398);
            return null;
        });
        captureTheme(app, output, "theme-dark-draft");
        theme(app, "Light");
        edt(() -> { category.setSelectedItem(originalCategory); return null; });
    }

    private static void launchThemeRestart(Preferences settings, Path fixture) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        Process restart = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
            CaptureScreens.class.getName(), "--verify-theme-restart", settings.name(), fixture.toString())
            .inheritIO().start();
        if (!restart.waitFor(15, TimeUnit.SECONDS)) {
            restart.destroyForcibly();
            throw new AssertionError("Theme restart check timed out");
        }
        if (restart.exitValue() != 0) throw new AssertionError("Theme restart check failed");
    }

    private static void verifyThemeRestart(Preferences settings, Path fixture) throws Exception {
        var users = new UserDirectory();
        var service = openService(fixture, users, TEST_CLOCK);
        CampusFixFrame app = edt(() -> {
            ThemeVerification.usePreferences(settings);
            CampusFixFrame window = new CampusFixFrame(service, users);
            window.setVisible(true);
            return window;
        });
        try {
            edt(() -> {
                if (!"Dark".equals(themeSelector(app).getSelectedItem())) throw new AssertionError("Theme reset on restart");
                verifyColors(find(app, JTextField.class, field -> labeled(field, "Username")), 0x282C32, 0xE5E7EB);
                return null;
            });
            login(app, "student");
            waitFor(() -> tableReady(app));
            Rectangle expected = new Rectangle(settings.getInt("workspace.x", 0), settings.getInt("workspace.y", 0),
                settings.getInt("workspace.width", 0), settings.getInt("workspace.height", 0));
            if (settings.getBoolean("workspace.maximized", false)) {
                waitFor(() -> (app.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH);
                edt(() -> { app.setExtendedState(Frame.NORMAL); return null; });
            }
            waitFor(() -> expected.equals(app.getBounds()));
        } finally {
            close(app);
        }
    }

    private static Rectangle savePlacement(CampusFixFrame app, Preferences settings) throws Exception {
        Rectangle expected = edt(() -> {
            var configuration = app.getGraphicsConfiguration();
            var screen = configuration.getBounds();
            var insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
            Rectangle placement = new Rectangle(screen.x + insets.left + 25, screen.y + insets.top + 28,
                Math.min(1030, screen.width - insets.left - insets.right - 50),
                Math.min(610, screen.height - insets.top - insets.bottom - 56));
            app.setExtendedState(Frame.NORMAL);
            app.setBounds(placement);
            return placement;
        });
        waitFor(() -> expected.equals(app.getBounds()));
        boolean maximize = Toolkit.getDefaultToolkit().isFrameStateSupported(Frame.MAXIMIZED_BOTH);
        if (maximize) {
            edt(() -> { app.setExtendedState(Frame.MAXIMIZED_BOTH); return null; });
            waitFor(() -> (app.getExtendedState() & Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH);
        }
        edt(() -> { app.dispatchEvent(new WindowEvent(app, WindowEvent.WINDOW_CLOSING)); return null; });
        waitFor(() -> !app.isShowing());
        if (settings.getInt("workspace.x", -1) != expected.x || settings.getInt("workspace.y", -1) != expected.y
            || settings.getInt("workspace.width", -1) != expected.width
            || settings.getInt("workspace.height", -1) != expected.height
            || settings.getBoolean("workspace.maximized", false) != maximize) {
            throw new AssertionError("Window preferences did not save normal bounds and maximized state");
        }
        return expected;
    }

    private static JComboBox<?> themeSelector(Container root) {
        return find(root, JComboBox.class, combo -> combo.isShowing() && combo.getItemCount() == 2
            && "Light".equals(combo.getItemAt(0)) && "Dark".equals(combo.getItemAt(1)));
    }

    private static void theme(Container root, String choice) throws Exception {
        edt(() -> {
            JComboBox<?> selector = themeSelector(root);
            JLabel label = find(root, JLabel.class, item -> item.getLabelFor() == selector);
            if (label == null || !"Theme".equals(label.getText())) throw new AssertionError("Missing theme label");
            selector.setSelectedItem(choice);
            ThemeVerification.verifyContrast();
            return null;
        });
    }

    private static void assertColor(Color actual, int expected, String location) {
        if (actual == null || (actual.getRGB() & 0xFFFFFF) != expected) {
            throw new AssertionError(String.format("Expected %s color #%06X, got %s", location, expected, actual));
        }
    }

    private static void captureTheme(Window window, Path output, String name) throws Exception {
        if (output != null) capture(window, output, name);
    }

    private static AbstractButton thumbnail(Container owner, String filename) {
        return find(owner, AbstractButton.class, button -> button.isShowing() && button.getIcon() != null
            && ("Preview " + filename).equals(button.getAccessibleContext().getAccessibleName()));
    }

    private static void verifyPhotoPreview(Container owner, String filename) throws Exception {
        verifyPhotoPreview(owner, filename, null, null);
    }

    private static void verifyPhotoPreview(Container owner, String filename, Path output, String captureName)
            throws Exception {
        AbstractButton preview = edt(() -> thumbnail(owner, filename));
        if (preview == null) throw new AssertionError("Missing thumbnail for " + filename);
        SwingUtilities.invokeLater(preview::doClick);
        waitFor(() -> dialog("Photograph preview") != null);
        JDialog dialog = edt(() -> dialog("Photograph preview"));
        edt(() -> {
            JLabel name = find(dialog, JLabel.class, label -> filename.equals(label.getText()));
            JLabel image = find(dialog, JLabel.class, label -> label.getIcon() != null);
            if (name == null || image == null || image.getIcon().getIconWidth() != 240
                || image.getIcon().getIconHeight() != 160) {
                throw new AssertionError("Expected photograph name and larger preview");
            }
            var icon = (javax.swing.ImageIcon) image.getIcon();
            var photo = (BufferedImage) icon.getImage();
            assertColor(new Color(photo.getRGB(0, 0)), TEST_PHOTO_COLOR, "original photograph pixel");
            return null;
        });
        captureTheme(dialog, output, captureName);
        click(dialog, "Close");
    }

    private static void verifyWorkspaceSizes(CampusFixFrame app) throws Exception {
        edt(() -> {
            Dimension original = app.getSize();
            try {
                for (Dimension size : new Dimension[] {new Dimension(1366, 768), new Dimension(1920, 1080),
                        app.getMinimumSize()}) {
                    app.setSize(size);
                    app.validate();
                    JTable table = find(app, JTable.class, Component::isShowing);
                    if (table.getVisibleRect().height < table.getRowHeight() * 2) {
                        throw new AssertionError("No usable complaint viewport at " + size);
                    }
                    for (String text : new String[] {"View details", "Export CSV…", "Sign out"}) {
                        AbstractButton control = button(app, text);
                        Rectangle bounds = SwingUtilities.convertRectangle(control.getParent(), control.getBounds(),
                            app.getContentPane());
                        if (!app.getContentPane().getBounds().contains(bounds)) {
                            throw new AssertionError(text + " clipped at " + size);
                        }
                    }
                }
            } finally {
                app.setSize(original);
                app.validate();
            }
            return null;
        });
    }

    private static void verifyCell(CampusFixFrame app, int id, String heading, String text,
                                   Integer background, int foreground) throws Exception {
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
            int expected = background != null ? background : row % 2 == 0 ? 0xFFFFFF : 0xF5F6F8;
            verifyColors(cell, expected, foreground);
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
            AbstractButton logout = find(app, AbstractButton.class, item -> item.isShowing() && "Sign out".equals(item.getText()));
            if (logout != null) logout.doClick();
            find(app, JTextField.class, field -> labeled(field, "Username")).setText(username);
            find(app, JPasswordField.class, Component::isShowing).setText("demo123");
            return null;
        });
        click(app, "Sign in");
    }

    private static void page(CampusFixFrame app, String name) throws Exception {
        click(app, name);
    }

    private static boolean hasTicket(CampusFixFrame app, int id, Status status) {
        return hasTicket(app, id, status.name());
    }

    private static boolean hasTicket(CampusFixFrame app, int id, String status) {
        JTable table = find(app, JTable.class, Component::isShowing);
        if (table == null) return false;
        for (int row = 0; row < table.getRowCount(); row++) {
            if (Integer.valueOf(id).equals(table.getValueAt(row, 0))
                && status.equals(table.getValueAt(row, 4))) return true;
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
        AbstractButton button = find(root, AbstractButton.class, item -> item.isShowing() && text.equals(item.getText()));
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
        BufferedImage shot = edt(() -> {
            Container content = ((javax.swing.RootPaneContainer) window).getRootPane();
            // Paint the live window alone, even when another desktop window covers it.
            var buffer = new BufferedImage(content.getWidth(), content.getHeight(),
                BufferedImage.TYPE_INT_RGB);
            var graphics = buffer.createGraphics();
            RepaintManager repaint = RepaintManager.currentManager(window);
            boolean buffering = repaint.isDoubleBufferingEnabled();
            repaint.setDoubleBufferingEnabled(false);
            try {
                content.paint(graphics);
            } finally {
                repaint.setDoubleBufferingEnabled(buffering);
                graphics.dispose();
            }
            return buffer;
        });
        ImageIO.write(shot, "png", output.resolve(name + ".png").toFile());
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

    private static boolean statistic(CampusFixFrame frame, String label, String value) {
        JLabel name = find(frame, JLabel.class, candidate -> candidate.isShowing() && label.equals(candidate.getText()));
        return name != null && name.getLabelFor() instanceof JLabel metric && value.equals(metric.getText());
    }

    private static void verifyStatisticsChart(CampusFixFrame frame, int palette) throws Exception {
        edt(() -> {
            JPanel chart = find(frame, JPanel.class, panel -> panel.isShowing()
                && "Complaints by status".equals(panel.getAccessibleContext().getAccessibleName()));
            if (chart == null) throw new AssertionError("Statistics chart is missing");
            BufferedImage image = new BufferedImage(chart.getWidth(), chart.getHeight(), BufferedImage.TYPE_INT_RGB);
            var graphics = image.createGraphics();
            try {
                chart.printAll(graphics);
            } finally {
                graphics.dispose();
            }
            int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
            if (Arrays.stream(pixels).noneMatch(pixel -> (pixel & 0xFFFFFF) == palette)) {
                throw new AssertionError("Statistics bars did not render at minimum size with the active theme");
            }
            return null;
        });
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
