package com.campusfix.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.util.prefs.Preferences;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.metal.DefaultMetalTheme;
import javax.swing.plaf.metal.MetalLookAndFeel;
import javax.swing.plaf.metal.OceanTheme;

/** Installs the Swing palette and restyles the open windows on the event-dispatch thread. */
final class ThemeManager {
    private static final String PREFERENCE_KEY = "theme";
    private static final String STYLE = "campusfix.themeStyle";
    private static Theme current = Theme.LIGHT;
    private static Preferences preferences;
    private static boolean initialized;

    enum Theme { LIGHT, DARK }

    enum Tone {
        CANVAS(0xF5F6F8, 0x181A1E),
        PAPER(0xFFFFFF, 0x202328),
        SIDEBAR(0xF0F2F5, 0x1C1F24),
        INK(0x20242A, 0xE5E7EB),
        MUTED(0x586170, 0xA1A7B0),
        LINE(0xDDE1E6, 0x363A42),
        INPUT(0xFFFFFF, 0x282C32),
        ACCENT(0x315C85, 0x527FA8),
        SELECTED(0xDFEAF4, 0x344C63),
        SELECTED_TEXT(0x315C85, 0xD9E9F8),
        ALTERNATE_ROW(0xF5F6F8, 0x24272D),
        FOCUS(0x315C85, 0x95C5F1);

        private final ColorUIResource light;
        private final ColorUIResource dark;

        Tone(int light, int dark) {
            this.light = new ColorUIResource(light);
            this.dark = new ColorUIResource(dark);
        }

        ColorUIResource color() {
            return isDark() ? dark : light;
        }

        void background(JComponent component) {
            style(component, () -> component.setBackground(color()));
        }

        void foreground(JComponent component) {
            style(component, () -> component.setForeground(color()));
        }
    }

    private ThemeManager() {}

    static void initialize() {
        if (initialized) return;
        Preferences settings = null;
        try {
            settings = Preferences.userNodeForPackage(ThemeManager.class);
        } catch (SecurityException unavailable) {
            // The selector still works for the current session.
        }
        initialize(settings);
    }

    static void initialize(Preferences settings) {
        preferences = settings;
        current = settings != null && Theme.DARK.name().equals(settings.get(PREFERENCE_KEY, ""))
            ? Theme.DARK : Theme.LIGHT;
        installDefaults();
        initialized = true;
    }

    static boolean isDark() {
        return current == Theme.DARK;
    }

    static void setTheme(Theme theme) {
        if (current == theme) return;
        current = theme;
        installDefaults();
        for (Window window : Window.getWindows()) {
            if (!window.isDisplayable()) continue;
            SwingUtilities.updateComponentTreeUI(window);
            refreshStyles(window);
            window.repaint();
        }
        if (preferences != null) {
            try {
                preferences.put(PREFERENCE_KEY, theme.name());
            } catch (SecurityException unavailable) {
                // The selected theme is already active for this session.
            }
        }
    }

    static void style(JComponent component, Runnable apply) {
        component.putClientProperty(STYLE, apply);
        apply.run();
    }

    private static void refreshStyles(Component component) {
        if (component instanceof JComponent swing && swing.getClientProperty(STYLE) instanceof Runnable apply) {
            apply.run();
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) refreshStyles(child);
        }
    }

    private static void installDefaults() {
        MetalLookAndFeel.setCurrentTheme(isDark() ? new DarkMetalTheme() : new OceanTheme());
        try {
            UIManager.setLookAndFeel(new MetalLookAndFeel());
        } catch (UnsupportedLookAndFeelException exception) {
            throw new IllegalStateException("The Swing Metal look and feel is unavailable.", exception);
        }
        UiColors.install();
    }

    static Preferences preferences() {
        return preferences;
    }

    private static final class DarkMetalTheme extends DefaultMetalTheme {
        @Override public String getName() { return "CampusFix Dark"; }
        @Override protected ColorUIResource getPrimary1() { return Tone.ACCENT.color(); }
        @Override protected ColorUIResource getPrimary2() { return Tone.SELECTED.color(); }
        @Override protected ColorUIResource getPrimary3() { return Tone.SELECTED.color(); }
        @Override protected ColorUIResource getSecondary1() { return Tone.LINE.color(); }
        @Override protected ColorUIResource getSecondary2() { return new ColorUIResource(0x525B67); }
        @Override protected ColorUIResource getSecondary3() { return Tone.INPUT.color(); }
        @Override protected ColorUIResource getBlack() { return Tone.INK.color(); }
        @Override protected ColorUIResource getWhite() { return Tone.PAPER.color(); }
        @Override public ColorUIResource getMenuSelectedForeground() { return Tone.SELECTED_TEXT.color(); }
        @Override public ColorUIResource getHighlightedTextColor() { return Tone.SELECTED_TEXT.color(); }
    }
}
