package com.campusfix.ui;

import com.campusfix.service.ComplaintService.PhotoPreview;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.util.List;
import javax.swing.JButton;
import javax.swing.SwingUtilities;

public final class SelectedPhotosTest {
    private SelectedPhotosTest() {}

    public static void run(List<Path> paths, PhotoPreview photo) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new SelectedPhotosPanel(ignored -> {});
            for (Path source : paths) panel.addPhoto(source, photo, () -> true);
            if (findButton(panel, "Attach Another Image").isEnabled()) {
                throw new AssertionError("Attach button must be disabled when three images are selected");
            }
            findButton(panel, "Remove").doClick(0);
            if (!panel.sources().equals(paths.subList(1, 3)) || !findButton(panel, "Attach Another Image").isEnabled()) {
                throw new AssertionError("Remove must update the submitted selection and allow another photo");
            }
            var scaled = ImagePreviewDialog.scaledIcon(photo.image(), 60, 60);
            if (scaled.getIconWidth() != 60 || scaled.getIconHeight() != 40) {
                throw new AssertionError("Image previews must preserve aspect ratio");
            }
            panel.clear();
            if (!panel.sources().isEmpty() || !findButton(panel, "Attach Image").isEnabled()) {
                throw new AssertionError("Successful submission must reset the photo section");
            }
        });
    }

    private static JButton findButton(Container root, String text) {
        for (Component child : root.getComponents()) {
            if (child instanceof JButton button && text.equals(button.getText())) return button;
            if (child instanceof Container container) {
                JButton result = findButton(container, text);
                if (result != null) return result;
            }
        }
        return null;
    }
}
