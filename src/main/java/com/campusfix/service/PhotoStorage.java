package com.campusfix.service;

import com.campusfix.model.ComplaintAttachment;
import com.campusfix.model.ComplaintAttachment.EvidenceType;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Validates photographs and manages the image files behind complaint attachment records. */
final class PhotoStorage {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int PREVIEW_SIZE = 1600;
    private final Path root;

    PhotoStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    ComplaintService.PhotoPreview preview(Path source) {
        Photo photo = validate(source);
        return new ComplaintService.PhotoPreview(photo.filename(), photo.bytes().length, photo.image());
    }

    List<ComplaintAttachment> store(int complaintId, List<Path> sources, EvidenceType evidenceType) {
        if (sources == null || sources.size() > ComplaintService.MAX_PHOTOS) {
            throw new ValidationException("Attach up to three photographs.");
        }
        if (sources.isEmpty()) return List.of();

        List<Photo> photos = sources.stream().map(this::validate).toList();
        List<ComplaintAttachment> saved = new ArrayList<>();
        try {
            checkedDirectory(root, true);
            checkedDirectory(root.resolve(Integer.toString(complaintId)), true);
            for (Photo photo : photos) {
                var attachment = new ComplaintAttachment(UUID.randomUUID(), complaintId, photo.filename(),
                    photo.bytes().length, photo.contentType(), evidenceType);
                try (var output = Files.newOutputStream(root.resolve(attachment.relativePath()),
                    StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW)) {
                    saved.add(attachment);
                    output.write(photo.bytes());
                }
            }
            return List.copyOf(saved);
        } catch (IOException exception) {
            throw discard(saved, new IllegalStateException("Could not save the complaint photographs.", exception));
        }
    }

    RuntimeException discard(List<ComplaintAttachment> attachments, RuntimeException failure) {
        boolean cleanupFailed = false;
        for (ComplaintAttachment attachment : attachments) {
            try {
                Path image = root.resolve(attachment.relativePath());
                checkedDirectory(root, false);
                checkedDirectory(image.getParent(), false);
                Files.deleteIfExists(image);
            } catch (IOException exception) {
                failure.addSuppressed(exception);
                cleanupFailed = true;
            }
        }
        if (cleanupFailed) {
            return new IllegalStateException(failure.getMessage() + " Some copied photographs could not be removed.",
                failure);
        }
        return failure;
    }

    BufferedImage read(ComplaintAttachment attachment) throws IOException {
        Path image = root.resolve(attachment.relativePath());
        checkedDirectory(root, false);
        checkedDirectory(image.getParent(), false);
        if (!Files.isRegularFile(image, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Photograph is unavailable.");
        }
        try (var input = Files.newInputStream(image, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length != attachment.sizeBytes() || bytes.length > MAX_BYTES) {
                throw new IOException("Photograph file size has changed.");
            }
            return decode(bytes, attachment.contentType());
        }
    }

    private static void checkedDirectory(Path directory, boolean create) throws IOException {
        if (create) Files.createDirectories(directory);
        Path actual = directory.toRealPath();
        Path expected = directory.getParent().toRealPath().resolve(directory.getFileName());
        if (!actual.equals(expected) || !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Invalid photograph storage directory.");
        }
    }

    private Photo validate(Path source) {
        if (source == null || !Files.isRegularFile(source)) {
            throw new ValidationException("Select a readable photograph file.");
        }
        String filename = source.getFileName().toString();
        String label = "Photograph " + filename + ": ";
        int dot = filename.lastIndexOf('.');
        String extension = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        String contentType = switch (extension) {
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            default -> throw new ValidationException(label + "choose a JPG, JPEG, or PNG file.");
        };
        byte[] bytes;
        try {
            Path actual = source.toRealPath();
            if (Files.exists(root) && actual.startsWith(root.toRealPath())) {
                throw new ValidationException("Choose a photograph from outside CampusFix attachment storage.");
            }
            try (var input = Files.newInputStream(actual, LinkOption.NOFOLLOW_LINKS)) {
                bytes = input.readNBytes(MAX_BYTES + 1);
            }
        } catch (IOException exception) {
            throw new ValidationException(label + "the file could not be read.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ValidationException(label + "photographs must be 5 MB or smaller.");
        }
        try {
            return new Photo(filename, bytes, contentType, decode(bytes, contentType));
        } catch (IOException exception) {
            throw new ValidationException(label + exception.getMessage());
        }
    }

    private static BufferedImage decode(byte[] bytes, String contentType) throws IOException {
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("The file is not a readable JPG, JPEG, or PNG image.");
            var reader = readers.next();
            try {
                String format = contentType.equals("image/png") ? "png" : "jpeg";
                if (!reader.getFormatName().equalsIgnoreCase(format)) {
                    throw new IOException("The file contents do not match its extension.");
                }
                if (format.equals("png")) verifyPngChunks(bytes);
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int longestSide = Math.max(width, height);
                if (width < 1 || height < 1 || longestSide > 32768 || (long) width * height > 100_000_000) {
                    throw new IOException("Image dimensions exceed the preview limit (100 megapixels and 32,768 pixels per side).");
                }
                boolean[] warned = {false};
                reader.addIIOReadWarningListener((source, warning) -> warned[0] = true);
                var parameters = reader.getDefaultReadParam();
                int step = (longestSide + PREVIEW_SIZE - 1) / PREVIEW_SIZE;
                parameters.setSourceSubsampling(step, step, 0, 0);
                BufferedImage image = reader.read(0, parameters);
                if (warned[0] || image == null) throw new IOException("The photograph is corrupted or incomplete.");
                return image;
            } finally {
                reader.dispose();
            }
        } catch (javax.imageio.IIOException | RuntimeException exception) {
            throw new IOException("The photograph is corrupted or unreadable.", exception);
        }
    }

    private static void verifyPngChunks(byte[] bytes) throws IOException {
        // ImageIO can decode pixels without reaching IEND or checking every PNG chunk checksum.
        var chunks = ByteBuffer.wrap(bytes);
        chunks.position(8);
        var checksum = new CRC32();
        while (chunks.remaining() >= 12) {
            int length = chunks.getInt();
            if (length < 0 || length > chunks.remaining() - 8) break;
            int start = chunks.position();
            int type = chunks.getInt();
            checksum.reset();
            checksum.update(bytes, start, length + 4);
            chunks.position(chunks.position() + length);
            if (chunks.getInt() != (int) checksum.getValue()) break;
            if (type == 0x49454E44 && length == 0) return; // IEND
        }
        throw new IOException("The PNG photograph is corrupted or incomplete.");
    }

    private record Photo(String filename, byte[] bytes, String contentType, BufferedImage image) {}
}
