package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.*;

import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.service.SlaStatus;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.KeyboardFocusManager;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.LineBorder;
import javax.swing.border.MatteBorder;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.table.DefaultTableCellRenderer;

/** Shared foreground and background pairs for the existing Swing views. */
enum UiColors {
    RED(0xFBEDEC, 0x913B36, 0x43292D, 0xF28B82),
    HIGH(0xFBF1ED, 0x85483B, 0x3D2B29, 0xF4A398),
    AMBER(0xF8F2DF, 0x73591E, 0x3A3120, 0xE5B85C),
    GREEN(0xE9F3EC, 0x306343, 0x25392F, 0x81C995),
    ASSIGNED(0xEEF2F6, 0x435B72, 0x2B3542, 0xBDCFE3),
    BLUE(0xE8EFF8, 0x315879, 0x273749, 0x8AB4F8),
    GREY(0xF3F4F6, 0x374151, 0x30353D, 0xD0D5DC),
    PRIMARY(0x315C85, 0xFFFFFF, 0x426D94, 0xF2F4F7);

    private final Color lightBackground;
    private final Color lightForeground;
    private final Color darkBackground;
    private final Color darkForeground;

    UiColors(int lightBackground, int lightForeground, int darkBackground, int darkForeground) {
        this.lightBackground = new Color(lightBackground);
        this.lightForeground = new Color(lightForeground);
        this.darkBackground = new Color(darkBackground);
        this.darkForeground = new Color(darkForeground);
    }

    Color background() {
        return ThemeManager.isDark() ? darkBackground : lightBackground;
    }

    Color foreground() {
        return ThemeManager.isDark() ? darkForeground : lightForeground;
    }

    static void install() {
        Font font = new Font("Segoe UI", Font.PLAIN, 13);
        if (!font.getFamily().equalsIgnoreCase("Segoe UI")) font = new Font(Font.SANS_SERIF, Font.PLAIN, 13);
        var defaults = UIManager.getLookAndFeelDefaults();
        for (Object key : new ArrayList<>(defaults.keySet())) {
            if (key.toString().endsWith(".font")) defaults.put(key, new FontUIResource(font));
            if (key.toString().endsWith(".gradient")) defaults.remove(key);
        }
        for (String key : new String[] {"Panel", "Viewport", "ScrollPane", "OptionPane", "FileChooser", "Table", "List",
                "PopupMenu", "MenuItem"}) {
            defaults.put(key + ".background", PAPER.color());
        }
        for (String key : new String[] {"Label", "Panel", "Table", "List", "OptionPane", "ToolTip", "CheckBox",
                "ComboBox", "MenuItem"}) {
            defaults.put(key + ".foreground", INK.color());
        }
        for (String key : new String[] {"TextField", "PasswordField", "TextArea", "ComboBox"}) {
            defaults.put(key + ".background", INPUT.color());
            defaults.put(key + ".foreground", INK.color());
            defaults.put(key + ".selectionBackground", SELECTED.color());
            defaults.put(key + ".selectionForeground", SELECTED_TEXT.color());
            defaults.put(key + ".inactiveForeground", MUTED.color());
            defaults.put(key + ".disabledForeground", MUTED.color());
            defaults.put(key + ".caretForeground", INK.color());
        }
        defaults.put("ComboBox.disabledBackground", CANVAS.color());
        defaults.put("MenuItem.selectionBackground", SELECTED.color());
        defaults.put("MenuItem.selectionForeground", SELECTED_TEXT.color());
        defaults.put("PopupMenu.border", edge(1, 1, 1, 1));
        for (String key : new String[] {"Button", "ToggleButton"}) {
            defaults.put(key + ".background", new ColorUIResource(GREY.background()));
            defaults.put(key + ".foreground", INK.color());
            defaults.put(key + ".select", SELECTED.color());
            defaults.put(key + ".disabledText", MUTED.color());
            defaults.put(key + ".focus", FOCUS.color());
        }
        defaults.put("OptionPane.messageForeground", INK.color());
        defaults.put("OptionPane.buttonPadding", 8);
        defaults.put("ComboBox.border", focusBorder(LINE::color));
        defaults.put("ComboBox.padding", new Insets(3, 6, 3, 6));
        defaults.put("ScrollPane.border", edge(1, 1, 1, 1));
        defaults.put("ToolTip.background", INPUT.color());
        defaults.put("ToolTip.border", edge(1, 1, 1, 1));
        defaults.put("CheckBox.disabledText", MUTED.color());
        defaults.put("CheckBox.focus", FOCUS.color());
        defaults.put("Button.border", BorderFactory.createCompoundBorder(focusBorder(LINE::color),
            BorderFactory.createEmptyBorder(5, 12, 5, 12)));
        for (String key : new String[] {"TextField.border", "PasswordField.border"}) {
            defaults.put(key, BorderFactory.createCompoundBorder(focusBorder(LINE::color),
                BorderFactory.createEmptyBorder(6, 8, 6, 8)));
        }
        defaults.put("TextArea.margin", new Insets(6, 8, 6, 8));
    }

    static Border focusBorder(Supplier<Color> resting) {
        return focusBorder(resting, FOCUS::color);
    }

    private static Border focusBorder(Supplier<Color> resting, Supplier<Color> focused) {
        return new LineBorder(resting.get()) {
            @Override public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
                g.setColor(c.hasFocus() ? focused.get() : resting.get());
                g.drawRect(x, y, w - 1, h - 1);
            }
        };
    }

    static void bindKey(JComponent target, int condition, KeyStroke key, String name, Runnable action) {
        target.getInputMap(condition).put(key, name);
        target.getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { action.run(); }
        });
    }

    static void escape(JDialog dialog, Runnable dismiss) {
        bindKey(dialog.getRootPane(), JComponent.WHEN_IN_FOCUSED_WINDOW, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            "dismiss", dismiss);
    }

    static void formTraversal(JTextArea area) {
        var manager = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        for (int direction : new int[] {KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS,
                KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS}) {
            area.setFocusTraversalKeys(direction, manager.getDefaultFocusTraversalKeys(direction));
        }
        area.setBorder(BorderFactory.createCompoundBorder(focusBorder(LINE::color),
            BorderFactory.createEmptyBorder(5, 7, 5, 7)));
    }

    static Border edge(int top, int left, int bottom, int right) {
        return new MatteBorder(top, left, bottom, right, LINE.color()) {
            @Override public void paintBorder(Component c, Graphics g, int x, int y, int w, int h) {
                color = LINE.color();
                super.paintBorder(c, g, x, y, w, h);
            }
        };
    }

    static JLabel heading(String text, int size) {
        JLabel label = new JLabel(text);
        label.setFont(label.getFont().deriveFont(Font.BOLD, size));
        return label;
    }

    static void styleTable(JTable table) {
        table.setRowHeight(32);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new TableCell());
        var header = table.getTableHeader();
        header.setFont(table.getFont().deriveFont(Font.BOLD, 12f));
        ThemeManager.style(table, () -> {
            table.setGridColor(LINE.color());
            table.setSelectionBackground(SELECTED.color());
            table.setSelectionForeground(SELECTED_TEXT.color());
            header.setForeground(MUTED.color());
            header.setBackground(CANVAS.color());
        });
        header.setPreferredSize(new Dimension(0, 32));
        var standard = header.getDefaultRenderer();
        header.setDefaultRenderer((t, value, selected, focus, row, column) -> {
            Component component = standard.getTableCellRendererComponent(t, value, selected, focus, row, column);
            if (component instanceof JLabel label) {
                label.setHorizontalAlignment(JLabel.LEADING);
                label.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
                label.setOpaque(true);
                label.setBackground(CANVAS.color());
                label.setForeground(MUTED.color());
            }
            return component;
        });
    }

    static JScrollPane scroll(Component view) {
        return new JScrollPane(view);
    }

    static UiColors priority(Severity severity) {
        return switch (severity) {
            case CRITICAL -> RED;
            case HIGH -> HIGH;
            case MEDIUM -> AMBER;
            case LOW -> GREEN;
        };
    }

    static UiColors status(Status status) {
        return switch (status) {
            case OPEN -> GREY;
            case ASSIGNED -> ASSIGNED;
            case IN_PROGRESS -> BLUE;
            case RESOLVED -> GREEN;
        };
    }

    static UiColors deadline(SlaStatus status) {
        return switch (status) {
            case ON_TRACK -> GREY;
            case RESOLVED_MET -> GREEN;
            case DUE_SOON -> AMBER;
            case OVERDUE, RESOLVED_BREACHED -> RED;
            case RESOLVED_UNKNOWN -> GREY;
        };
    }

    void apply(JComponent component) {
        component.setOpaque(true);
        component.setBackground(background());
        component.setForeground(foreground());
    }

    JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        ThemeManager.style(label, () -> apply(label));
        return label;
    }

    JButton button(String text) {
        JButton button = new JButton(text);
        button.setOpaque(true);
        button.setFocusPainted(false);
        button.setRolloverEnabled(true);
        Border edge = this == PRIMARY ? focusBorder(this::background, this::foreground) : focusBorder(LINE::color);
        button.setBorder(BorderFactory.createCompoundBorder(edge, BorderFactory.createEmptyBorder(5, 12, 5, 12)));
        Runnable paint = () -> {
            Color fill = background();
            if (button.getModel().isRollover()) {
                fill = ThemeManager.isDark() && this != PRIMARY ? fill.brighter() : fill.darker();
            }
            button.setBackground(button.isEnabled() ? fill : CANVAS.color());
            button.setForeground(button.isEnabled() ? foreground() : MUTED.color());
        };
        ThemeManager.style(button, paint);
        button.addChangeListener(event -> paint.run());
        return button;
    }

    void message(Component owner, String text, String title, int messageType) {
        JTextArea message = new JTextArea(text, 0, 32);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setFont(UIManager.getFont("Label.font"));
        message.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        ThemeManager.style(message, () -> apply(message));
        JOptionPane.showMessageDialog(owner, message, title, messageType);
    }

    boolean confirm(Component owner, String message, JComponent input, String title, String action) {
        Component focus = input instanceof JScrollPane scroll ? scroll.getViewport().getView() : input;
        JLabel label = new JLabel(message);
        Dimension size = label.getPreferredSize();
        label.setPreferredSize(new Dimension(size.width + 16, size.height));
        label.setLabelFor(focus);
        return confirm(owner, new Object[] {label, input}, title, action, "Cancel", focus);
    }

    boolean confirm(Component owner, Object content, String title, String action, String dismiss, Component focus) {
        JButton approve = button(action);
        JButton cancel = GREY.button(dismiss);
        Object message = content;
        if (content instanceof String text) {
            JTextArea wrapped = new JTextArea(text, 0, 38);
            wrapped.setEditable(false);
            wrapped.setFocusable(false);
            wrapped.setOpaque(false);
            wrapped.setFont(UIManager.getFont("Label.font"));
            wrapped.setBorder(null);
            wrapped.setLineWrap(true);
            wrapped.setWrapStyleWord(true);
            wrapped.setSize(wrapped.getPreferredSize().width, Short.MAX_VALUE);
            message = wrapped;
        }
        JOptionPane pane = new JOptionPane(message, JOptionPane.PLAIN_MESSAGE,
            JOptionPane.OK_CANCEL_OPTION, null, new Object[] {cancel, approve}, focus == null ? cancel : approve) {
            @Override
            public void selectInitialValue() {
                (focus == null ? cancel : focus).requestFocusInWindow();
            }
        };
        approve.addActionListener(event -> pane.setValue(approve));
        cancel.addActionListener(event -> pane.setValue(cancel));
        var dialog = pane.createDialog(owner, title);
        dialog.setResizable(content instanceof JScrollPane);
        try {
            dialog.getRootPane().setDefaultButton(focus == null ? cancel : approve);
            dialog.setVisible(true);
            return pane.getValue() == approve;
        } finally {
            dialog.dispose();
        }
    }

    static class TableCell extends DefaultTableCellRenderer {
        TableCell() {
            putClientProperty("html.disable", Boolean.TRUE);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                        boolean focused, int row, int column) {
            // Swing reuses the renderer, including after a selected row is deselected.
            setForeground(null);
            setBackground(null);
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setHorizontalAlignment(value instanceof Number ? SwingConstants.TRAILING : SwingConstants.LEADING);
            setBorder(BorderFactory.createCompoundBorder(
                focused ? BorderFactory.createLineBorder(FOCUS.color()) : BorderFactory.createEmptyBorder(1, 1, 1, 1),
                BorderFactory.createEmptyBorder(0, 7, 0, 7)));
            setToolTipText(value == null ? null : value.toString());
            if (!selected) {
                setBackground(row % 2 == 0 ? PAPER.color() : ALTERNATE_ROW.color());
                setForeground(INK.color());
            }
            return this;
        }
    }

    String prompt(Component owner, String message, String title, String action) {
        JTextArea input = new JTextArea(4, 32);
        input.setLineWrap(true);
        input.setWrapStyleWord(true);
        formTraversal(input);
        input.getAccessibleContext().setAccessibleName(message);
        return confirm(owner, message, scroll(input), title, action) ? input.getText() : null;
    }
}
