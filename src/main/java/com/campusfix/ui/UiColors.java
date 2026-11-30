package com.campusfix.ui;

import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.service.SlaStatus;
import java.awt.Color;
import java.awt.Component;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.UIManager;

/** Shared foreground and background pairs for the existing Swing views. */
record UiColors(Color background, Color foreground) {
    static final UiColors RED = new UiColors(0xFEE2E2, 0xB91C1C);
    static final UiColors ORANGE = new UiColors(0xFFEDD5, 0xC2410C);
    static final UiColors AMBER = new UiColors(0xFEF3C7, 0xA16207);
    static final UiColors GREEN = new UiColors(0xDCFCE7, 0x15803D);
    static final UiColors BLUE = new UiColors(0xDBEAFE, 0x1E40AF);
    static final UiColors PURPLE = new UiColors(0xF3E8FF, 0x6B21A8);
    static final UiColors GREY = new UiColors(0xF3F4F6, 0x374151);

    private UiColors(int background, int foreground) {
        this(new Color(background), new Color(foreground));
    }

    static UiColors priority(Severity severity) {
        return switch (severity) {
            case CRITICAL -> RED;
            case HIGH -> ORANGE;
            case MEDIUM -> AMBER;
            case LOW -> GREEN;
        };
    }

    static UiColors status(Status status) {
        return switch (status) {
            case OPEN -> AMBER;
            case ASSIGNED -> BLUE;
            case IN_PROGRESS -> PURPLE;
            case RESOLVED -> GREEN;
        };
    }

    static UiColors deadline(SlaStatus status) {
        return switch (status) {
            case ON_TRACK, RESOLVED_MET -> GREEN;
            case DUE_SOON -> AMBER;
            case OVERDUE, RESOLVED_BREACHED -> RED;
            case RESOLVED_UNKNOWN -> GREY;
        };
    }

    void apply(JComponent component) {
        component.setOpaque(true);
        component.setBackground(background);
        component.setForeground(foreground);
    }

    JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        apply(label);
        return label;
    }

    JButton button(String text) {
        JButton button = new JButton(text);
        apply(button);
        return button;
    }

    void message(Component owner, String text, String title, int messageType) {
        JTextArea message = new JTextArea(text, 0, 36);
        message.setEditable(false);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setFont(UIManager.getFont("Label.font"));
        message.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        apply(message);
        JOptionPane.showMessageDialog(owner, message, title, messageType);
    }

    boolean confirm(Component owner, String message, JComponent input, String title, String action) {
        JLabel label = new JLabel(message);
        label.setLabelFor(input);
        JButton approve = button(action);
        JButton cancel = GREY.button("Cancel");
        JOptionPane pane = new JOptionPane(new Object[] {label, input}, JOptionPane.QUESTION_MESSAGE,
            JOptionPane.OK_CANCEL_OPTION, null, new Object[] {approve, cancel}, approve) {
            @Override
            public void selectInitialValue() {
                input.requestFocusInWindow();
            }
        };
        approve.addActionListener(event -> pane.setValue(approve));
        cancel.addActionListener(event -> pane.setValue(cancel));
        var dialog = pane.createDialog(owner, title);
        try {
            dialog.getRootPane().setDefaultButton(approve);
            dialog.setVisible(true);
            return pane.getValue() == approve;
        } finally {
            dialog.dispose();
        }
    }

    String prompt(Component owner, String message, String title, String action) {
        JTextField input = new JTextField(25);
        return confirm(owner, message, input, title, action) ? input.getText() : null;
    }
}
