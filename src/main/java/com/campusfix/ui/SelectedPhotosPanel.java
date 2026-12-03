package com.campusfix.ui;

import static com.campusfix.ui.ThemeManager.Tone.MUTED;

import com.campusfix.service.ComplaintService;
import com.campusfix.service.ComplaintService.PhotoPreview;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

final class SelectedPhotosPanel extends JPanel {
    private final List<Selection> selections = new ArrayList<>();
    private final JPanel rows = new JPanel(new GridLayout(0, 1, 0, 4));
    private final JButton attach = UiColors.GREY.button("Attach Image");

    SelectedPhotosPanel(Consumer<SelectedPhotosPanel> choose) {
        this("Photographic Evidence", choose);
    }

    SelectedPhotosPanel(String heading, Consumer<SelectedPhotosPanel> choose) {
        super(new BorderLayout(0, 4));
        add(UiColors.heading(heading, 14), BorderLayout.NORTH);
        add(rows, BorderLayout.CENTER);
        JPanel controls = new JPanel(new BorderLayout(0, 4));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        attach.addActionListener(event -> choose.accept(this));
        actions.add(attach);
        controls.add(actions, BorderLayout.NORTH);
        JLabel limits = new JLabel("Optional · JPG, JPEG, PNG · Up to 3 images, 5 MB each");
        MUTED.foreground(limits);
        controls.add(limits, BorderLayout.SOUTH);
        add(controls, BorderLayout.SOUTH);
    }

    void addPhoto(Path source, PhotoPreview photo, BooleanSupplier canRemove) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        var selection = new Selection(source, row, new ImagePreviewDialog.Photo(photo.filename(), photo.image()));
        JButton preview = UiColors.GREY.button("");
        preview.setPreferredSize(new Dimension(68, 48));
        preview.setIcon(ImagePreviewDialog.scaledIcon(photo.image(), 62, 42));
        preview.getAccessibleContext().setAccessibleName("Preview " + photo.filename());
        preview.setToolTipText("Preview " + photo.filename());
        preview.addActionListener(event -> ImagePreviewDialog.show(preview,
            selections.stream().map(Selection::photo).toList(), selections.indexOf(selection)));
        row.add(preview, BorderLayout.WEST);

        JPanel metadata = new JPanel(new GridLayout(2, 1));
        metadata.add(ImagePreviewDialog.filenameLabel(photo.filename(), 190));
        JLabel size = new JLabel(ImagePreviewDialog.fileSize(photo.sizeBytes()));
        MUTED.foreground(size);
        metadata.add(size);
        row.add(metadata, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 5));
        JButton remove = UiColors.GREY.button("Remove");
        remove.getAccessibleContext().setAccessibleName("Remove " + photo.filename());
        remove.addActionListener(event -> {
            if (!canRemove.getAsBoolean()) return;
            selections.remove(selection);
            rows.remove(selection.row());
            updateRows();
        });
        actions.add(remove);
        row.add(actions, BorderLayout.EAST);
        selections.add(selection);
        rows.add(row);
        updateRows();
    }

    List<Path> sources() {
        return selections.stream().map(Selection::source).toList();
    }

    void clear() {
        selections.clear();
        rows.removeAll();
        updateRows();
    }

    private void updateRows() {
        attach.setEnabled(selections.size() < ComplaintService.MAX_PHOTOS);
        attach.setText(selections.isEmpty() ? "Attach Image" : "Attach Another Image");
        revalidate();
        repaint();
    }

    private record Selection(Path source, JPanel row, ImagePreviewDialog.Photo photo) {}
}
