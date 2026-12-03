package com.campusfix.persistence;

import com.campusfix.model.ComplaintAttachment;
import com.campusfix.model.ComplaintAttachment.EvidenceType;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Shared encoding for the attachment field in the file and SQLite repositories. */
final class AttachmentMetadata {
    private AttachmentMetadata() {}

    static String encode(List<ComplaintAttachment> attachments) {
        return attachments.stream().map(attachment -> String.join("|",
            attachment.id().toString(), attachment.relativePath(),
            Base64.getEncoder().encodeToString(attachment.originalFilename().getBytes(StandardCharsets.UTF_8)),
            Long.toString(attachment.sizeBytes()), attachment.contentType()))
            .collect(Collectors.joining("\n"));
    }

    static List<ComplaintAttachment> decode(int complaintId, String metadata) {
        return decode(complaintId, metadata, EvidenceType.BEFORE);
    }

    static List<ComplaintAttachment> decode(int complaintId, String metadata, EvidenceType evidenceType) {
        if (metadata.isEmpty()) return List.of();
        return Arrays.stream(metadata.split("\n", -1)).map(row -> {
            String[] fields = row.split("\\|", -1);
            if (fields.length != 5) throw new IllegalArgumentException("Invalid attachment metadata");
            String name = new String(Base64.getDecoder().decode(fields[2]), StandardCharsets.UTF_8);
            var attachment = new ComplaintAttachment(UUID.fromString(fields[0]), complaintId, name,
                Long.parseLong(fields[3]), fields[4], evidenceType);
            if (!attachment.relativePath().equals(fields[1])) {
                throw new IllegalArgumentException("Invalid attachment path");
            }
            return attachment;
        }).toList();
    }
}
