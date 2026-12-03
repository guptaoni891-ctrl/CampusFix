package com.campusfix.ui;

import java.awt.Color;
import java.util.prefs.Preferences;
import javax.swing.UIManager;

/** Theme checks used by the graphical verification harness. */
public final class ThemeVerification {
    private ThemeVerification() {}

    public static void usePreferences(Preferences preferences) {
        ThemeManager.initialize(preferences);
    }

    public static void verifyContrast() {
        for (UiColors colors : UiColors.values()) {
            verifyContrast(colors.foreground(), colors.background(), colors.name());
        }
        verifyDefaults("TextField");
        verifyDefaults("TextArea");
        verifyDefaults("ComboBox");
        verifyDefaults("ToolTip");
        verifyContrast(ThemeManager.Tone.SELECTED_TEXT.color(), ThemeManager.Tone.SELECTED.color(), "selection");
        verifyContrast(ThemeManager.Tone.MUTED.color(), ThemeManager.Tone.ALTERNATE_ROW.color(), "muted table text");
    }

    private static void verifyDefaults(String component) {
        verifyContrast(UIManager.getColor(component + ".foreground"), UIManager.getColor(component + ".background"),
            component);
    }

    private static void verifyContrast(Color foreground, Color background, String name) {
        double text = luminance(foreground);
        double fill = luminance(background);
        if ((Math.max(text, fill) + 0.05) / (Math.min(text, fill) + 0.05) < 4.5) {
            throw new AssertionError("Low contrast for " + name);
        }
    }

    private static double luminance(Color color) {
        return 0.2126 * linear(color.getRed()) + 0.7152 * linear(color.getGreen()) + 0.0722 * linear(color.getBlue());
    }

    private static double linear(int component) {
        double channel = component / 255.0;
        return channel <= 0.04045 ? channel / 12.92 : Math.pow((channel + 0.055) / 1.055, 2.4);
    }
}
