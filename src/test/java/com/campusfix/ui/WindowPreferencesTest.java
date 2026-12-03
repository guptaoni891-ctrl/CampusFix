package com.campusfix.ui;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.List;

public final class WindowPreferencesTest {
    private WindowPreferencesTest() {}

    public static void run() {
        Rectangle primary = new Rectangle(0, 0, 1280, 760);
        Rectangle secondary = new Rectangle(-1600, 0, 1600, 900);
        Dimension defaults = new Dimension(1200, 660);
        Dimension minimum = new Dimension(820, 450);
        Rectangle onSecondary = new Rectangle(-1300, 100, 980, 540);
        require(WindowPreferences.fit(onSecondary, defaults, minimum, List.of(primary, secondary))
            .equals(onSecondary), "Restore a window on a monitor to the left of the primary display");
        require(WindowPreferences.fit(onSecondary, defaults, minimum, List.of(primary))
            .equals(new Rectangle(150, 110, 980, 540)), "Center a window after its monitor is removed");
        require(WindowPreferences.fit(new Rectangle(1200, 740, 1200, 800), defaults, minimum, List.of(primary))
            .equals(new Rectangle(80, 0, 1200, 760)), "Fit oversized and partly off-screen bounds to the usable area");
        Rectangle small = new Rectangle(30, 30, 640, 400);
        require(WindowPreferences.fit(null, defaults, minimum, List.of(small)).equals(small),
            "Fit even when the usable screen is smaller than the preferred minimum");
        System.out.println("PASS: window placement on overlapping, removed, and smaller displays");
    }

    private static void require(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
}
