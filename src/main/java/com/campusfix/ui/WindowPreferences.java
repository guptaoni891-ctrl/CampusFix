package com.campusfix.ui;

import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.prefs.Preferences;
import javax.swing.JFrame;

/** Remembers normal bounds separately from the maximized state. */
final class WindowPreferences {
    private final JFrame frame;
    private final Preferences settings;
    private String prefix;
    private Rectangle normalBounds;

    WindowPreferences(JFrame frame, Preferences settings) {
        this.frame = frame;
        this.settings = settings;
        frame.addComponentListener(new ComponentAdapter() {
            @Override public void componentMoved(ComponentEvent event) { rememberNormalBounds(); }
            @Override public void componentResized(ComponentEvent event) { rememberNormalBounds(); }
        });
    }

    void restore(String mode, Dimension defaultSize, Dimension minimumSize) {
        save();
        prefix = mode + ".";
        Rectangle saved = null;
        boolean maximized = false;
        if (settings != null) {
            try {
                int width = settings.getInt(prefix + "width", 0);
                int height = settings.getInt(prefix + "height", 0);
                if (width > 0 && height > 0) {
                    saved = new Rectangle(settings.getInt(prefix + "x", 0), settings.getInt(prefix + "y", 0),
                        width, height);
                    maximized = settings.getBoolean(prefix + "maximized", false);
                }
            } catch (SecurityException unavailable) {
                // The window can still open with its default placement.
            }
        }
        frame.setExtendedState(Frame.NORMAL);
        List<Rectangle> displays = usableDisplays();
        normalBounds = fit(saved, defaultSize, minimumSize, displays);
        Rectangle display = bestDisplay(normalBounds, displays);
        frame.setMinimumSize(new Dimension(Math.min(minimumSize.width, display.width),
            Math.min(minimumSize.height, display.height)));
        frame.setBounds(normalBounds);
        if (maximized) frame.setExtendedState(Frame.MAXIMIZED_BOTH);
    }

    void save() {
        rememberNormalBounds();
        if (settings == null || prefix == null || normalBounds == null) return;
        try {
            settings.putInt(prefix + "x", normalBounds.x);
            settings.putInt(prefix + "y", normalBounds.y);
            settings.putInt(prefix + "width", normalBounds.width);
            settings.putInt(prefix + "height", normalBounds.height);
            settings.putBoolean(prefix + "maximized", (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0);
        } catch (SecurityException unavailable) {
            // The window remains usable when preferences are restricted.
        }
    }

    private void rememberNormalBounds() {
        if (prefix != null && frame.isShowing() && frame.getExtendedState() == Frame.NORMAL) {
            normalBounds = frame.getBounds();
        }
    }

    static Rectangle fit(Rectangle saved, Dimension defaultSize, Dimension minimum, List<Rectangle> displays) {
        Rectangle display = saved == null ? displays.get(0) : bestDisplay(saved, displays);
        int width = Math.min(display.width, Math.max(minimum.width, saved == null ? defaultSize.width : saved.width));
        int height = Math.min(display.height, Math.max(minimum.height, saved == null ? defaultSize.height : saved.height));
        if (saved == null || !display.intersects(saved)) {
            return new Rectangle(display.x + (display.width - width) / 2,
                display.y + (display.height - height) / 2, width, height);
        }
        int x = Math.max(display.x, Math.min(saved.x, display.x + display.width - width));
        int y = Math.max(display.y, Math.min(saved.y, display.y + display.height - height));
        return new Rectangle(x, y, width, height);
    }

    private static Rectangle bestDisplay(Rectangle saved, List<Rectangle> displays) {
        return displays.stream().filter(display -> display.intersects(saved))
            .max(Comparator.comparingLong(display -> {
                Rectangle overlap = display.intersection(saved);
                return (long) overlap.width * overlap.height;
            })).orElse(displays.get(0));
    }

    private static List<Rectangle> usableDisplays() {
        var environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        var primary = environment.getDefaultScreenDevice();
        return Arrays.stream(environment.getScreenDevices())
            .sorted(Comparator.comparing(device -> device != primary))
            .map(device -> {
                var configuration = device.getDefaultConfiguration();
                Rectangle bounds = configuration.getBounds();
                var insets = Toolkit.getDefaultToolkit().getScreenInsets(configuration);
                return new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                    bounds.width - insets.left - insets.right, bounds.height - insets.top - insets.bottom);
            }).toList();
    }
}
