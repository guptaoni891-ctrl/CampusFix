package com.campusfix.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.ImageIcon;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

final class ImagePreviewDialog {
    private ImagePreviewDialog() {}

    static void show(Component parent, List<Photo> photos, int start) {
        if (photos.isEmpty()) return;
        var owner = parent instanceof java.awt.Window window ? window : SwingUtilities.getWindowAncestor(parent);
        var dialog = new JDialog(owner, "Photograph preview", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        var display = owner.getGraphicsConfiguration();
        var bounds = display.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(display);
        int preferredWidth = 430;
        int preferredHeight = 240;
        for (Photo photo : photos) {
            if (photo.image() == null) continue;
            preferredWidth = Math.max(preferredWidth, photo.image().getWidth());
            preferredHeight = Math.max(preferredHeight, photo.image().getHeight());
        }
        int width = Math.min(Math.min(980, preferredWidth), Math.max(1, bounds.width - insets.left - insets.right - 80));
        int height = Math.min(Math.min(720, preferredHeight), Math.max(1, bounds.height - insets.top - insets.bottom - 150));

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JPanel header = new JPanel(new BorderLayout(8, 0));
        JLabel filename = filenameLabel(" ", width);
        JLabel position = new JLabel();
        header.add(filename, BorderLayout.CENTER);
        header.add(position, BorderLayout.EAST);
        content.add(header, BorderLayout.NORTH);
        JLabel picture = new JLabel("Photograph unavailable", JLabel.CENTER);
        JScrollPane scroll = UiColors.scroll(picture);
        scroll.setPreferredSize(new Dimension(width, height));
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getHorizontalScrollBar().setUnitIncrement(24);
        content.add(scroll, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        var previous = UiColors.GREY.button("Previous");
        var next = UiColors.GREY.button("Next");
        var size = UiColors.GREY.button("Full preview");
        size.setToolTipText("Display the decoded preview at full size. Large files may be downsampled.");
        var close = UiColors.GREY.button("Close");
        var controller = new Object() {
            private int index = start;
            private boolean fit = true;

            void renderImage() {
                BufferedImage image = photos.get(index).image();
                picture.setText(image == null ? "Photograph unavailable" : null);
                var extent = scroll.getViewport().getExtentSize();
                int availableWidth = extent.width > 0 ? extent.width : width;
                int availableHeight = extent.height > 0 ? extent.height : height;
                size.setEnabled(image != null && (!fit || image.getWidth() > availableWidth
                    || image.getHeight() > availableHeight));
                picture.setIcon(image == null ? null : fit
                    ? scaledIcon(image, availableWidth, availableHeight) : new ImageIcon(image));
            }

            void select(int newIndex) {
                if (newIndex < 0 || newIndex >= photos.size()) return;
                index = newIndex;
                Photo photo = photos.get(index);
                filename.setText(photo.filename());
                filename.setToolTipText("File: " + photo.filename());
                String number = photos.size() > 1 ? (index + 1) + " / " + photos.size() : "";
                position.setText(photo.stage().isEmpty() ? number
                    : photo.stage() + (number.isEmpty() ? "" : "  ·  " + number));
                position.setPreferredSize(null);
                Dimension positionSize = position.getPreferredSize();
                position.setPreferredSize(new Dimension(positionSize.width + 6, positionSize.height));
                previous.setEnabled(index > 0);
                next.setEnabled(index + 1 < photos.size());
                picture.getAccessibleContext().setAccessibleName(photo.image() == null
                    ? "Photograph unavailable: " + photo.filename() : photo.filename());
                renderImage();
                scroll.getViewport().setViewPosition(new java.awt.Point());
            }

            void switchSize() {
                fit = !fit;
                size.setText(fit ? "Full preview" : "Fit to window");
                renderImage();
                scroll.getViewport().setViewPosition(new java.awt.Point());
            }
        };
        // Resize the fitted image after layout settles so dragging the window stays responsive.
        Timer resize = new Timer(90, event -> controller.renderImage());
        resize.setRepeats(false);
        scroll.getViewport().addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { resize.restart(); }
        });
        if (photos.size() > 1) {
            previous.addActionListener(event -> controller.select(controller.index - 1));
            next.addActionListener(event -> controller.select(controller.index + 1));
            actions.add(previous);
            actions.add(next);
            position.getAccessibleContext().setAccessibleName("Photograph position");
        }
        size.addActionListener(event -> controller.switchSize());
        actions.add(size);
        close.addActionListener(event -> dialog.dispose());
        actions.add(close);
        content.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        UiColors.escape(dialog, dialog::dispose);
        UiColors.bindKey(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW,
            KeyStroke.getKeyStroke("alt LEFT"), "previous", () -> controller.select(controller.index - 1));
        UiColors.bindKey(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW,
            KeyStroke.getKeyStroke("alt RIGHT"), "next", () -> controller.select(controller.index + 1));
        previous.setToolTipText("Previous photograph (Alt+Left)");
        next.setToolTipText("Next photograph (Alt+Right)");
        close.setToolTipText("Close preview (Esc)");
        controller.select(start);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        SwingUtilities.invokeLater(close::requestFocusInWindow);
        dialog.setVisible(true);
        resize.stop();
    }

    static JLabel filenameLabel(String filename, int maxWidth) {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        label.setText(filename);
        label.setToolTipText("File: " + filename);
        var size = label.getPreferredSize();
        size.width = Math.min(size.width + 8, maxWidth);
        label.setPreferredSize(size);
        label.setMaximumSize(size);
        return label;
    }

    static String fileSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    static ImageIcon scaledIcon(BufferedImage photo, int maxWidth, int maxHeight) {
        double scale = Math.min(1, Math.min((double) maxWidth / photo.getWidth(),
            (double) maxHeight / photo.getHeight()));
        if (scale == 1) return new ImageIcon(photo);
        int width = Math.max(1, (int) Math.round(photo.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(photo.getHeight() * scale));
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(photo, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return new ImageIcon(scaled);
    }

    record Photo(String filename, BufferedImage image, String stage) {
        Photo(String filename, BufferedImage image) {
            this(filename, image, "");
        }
    }
}
