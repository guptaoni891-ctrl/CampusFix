package com.campusfix.persistence;

import com.campusfix.model.ComplaintAttachment.EvidenceType;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Separate versioned event file that leaves legacy complaint records unchanged. */
public final class FileTicketEventRepository implements TicketEventRepository {
    private final Path path;
    private final Map<Long, TicketEvent> events = new LinkedHashMap<>();

    public FileTicketEventRepository(Path path) {
        this.path = path;
        load();
    }

    private void load() {
        if (Files.notExists(path)) return;
        int lineNumber = 0;
        try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) continue;
                try {
                    String[] fields = line.split("\\t", -1);
                    if (fields.length != 7 && fields.length != 8 && fields.length != 9) {
                        throw new IllegalArgumentException("expected 7, 8 or 9 fields but found " + fields.length);
                    }
                    for (int index = 0; index < fields.length; index++) fields[index] = decode(fields[index]);
                    boolean hasRepairEvidence = fields.length == 9;
                    boolean hasRating = fields.length == 8;
                    String version = fields[fields.length - 1];
                    String expectedVersion = hasRepairEvidence ? "v2" : hasRating ? "v3" : "v1";
                    if (!expectedVersion.equals(version)) {
                        throw new IllegalArgumentException("unsupported event record version " + version);
                    }
                    int complaintId = Integer.parseInt(fields[1]);
                    TicketEvent event = new TicketEvent(
                        Long.parseLong(fields[0]), complaintId, fields[2],
                        TicketEventType.valueOf(fields[3]), LocalDateTime.parse(fields[4]),
                        fields[5], hasRepairEvidence ? fields[6] : null,
                        hasRepairEvidence ? AttachmentMetadata.decode(complaintId, fields[7], EvidenceType.AFTER)
                            : List.of(), hasRating ? Integer.valueOf(fields[6]) : null);
                    if (events.putIfAbsent(event.getEventId(), event) != null) {
                        throw new IllegalArgumentException("duplicate event ID " + event.getEventId());
                    }
                } catch (RuntimeException exception) {
                    throw new IOException("Malformed ticket event at line " + lineNumber + ": " + exception.getMessage(), exception);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not load ticket event file " + path + ". " + exception.getMessage(), exception);
        }
    }

    @Override
    public synchronized List<TicketEvent> findByComplaintId(int complaintId) {
        return events.values().stream()
            .filter(event -> event.getComplaintId() == complaintId)
            .sorted(Comparator.comparing(TicketEvent::getTimestamp).thenComparingLong(TicketEvent::getEventId))
            .toList();
    }

    @Override
    public synchronized long nextId() {
        return events.keySet().stream().mapToLong(Long::longValue).max().orElse(0L) + 1;
    }

    @Override
    public synchronized void save(TicketEvent event) {
        if (events.containsKey(event.getEventId())) {
            throw new IllegalStateException("Duplicate ticket event ID: " + event.getEventId());
        }
        Path temporary = null;
        try {
            Path directory = path.toAbsolutePath().getParent();
            Files.createDirectories(directory);
            Map<Long, TicketEvent> replacement = new LinkedHashMap<>(events);
            replacement.put(event.getEventId(), event);
            temporary = Files.createTempFile(directory, "campusfix-events-", ".tmp");
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                for (TicketEvent stored : replacement.values()) {
                    List<String> fields = new ArrayList<>(List.of(
                        String.valueOf(stored.getEventId()), String.valueOf(stored.getComplaintId()),
                        stored.getActorId(), stored.getEventType().name(), stored.getTimestamp().toString(),
                        stored.getNote() == null ? "" : stored.getNote()));
                    if (stored.getRating() != null) {
                        fields.add(stored.getRating().toString());
                        fields.add("v3");
                    } else if (stored.getRepairNote() != null || !stored.getRepairPhotographs().isEmpty()) {
                        fields.add(stored.getRepairNote() == null ? "" : stored.getRepairNote());
                        fields.add(AttachmentMetadata.encode(stored.getRepairPhotographs()));
                        fields.add("v2");
                    } else {
                        fields.add("v1");
                    }
                    writer.write(String.join("\t", fields.stream().map(FileTicketEventRepository::encode).toList()));
                    writer.newLine();
                }
            }
            replaceFile(temporary, path);
            temporary = null;
            events.clear();
            events.putAll(replacement);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to save ticket activity to " + path, exception);
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            }
        }
    }

    private static void replaceFile(Path temporary, Path destination) throws IOException {
        try {
            Files.move(temporary, destination,
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
