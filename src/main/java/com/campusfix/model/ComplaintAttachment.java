package com.campusfix.model;

import java.util.Objects;
import java.util.UUID;

/** Immutable metadata for a photograph in CampusFix's local storage. */
public record ComplaintAttachment(UUID id, int complaintId, String originalFilename,
                                  long sizeBytes, String contentType, EvidenceType evidenceType) {
    public enum EvidenceType { BEFORE, AFTER }

    public ComplaintAttachment(UUID id, int complaintId, String originalFilename, long sizeBytes,
                               String contentType) {
        this(id, complaintId, originalFilename, sizeBytes, contentType, EvidenceType.BEFORE);
    }

    public ComplaintAttachment {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(originalFilename, "originalFilename");
        Objects.requireNonNull(evidenceType, "evidenceType");
        if (!"image/jpeg".equals(contentType) && !"image/png".equals(contentType)) {
            throw new IllegalArgumentException("Unsupported attachment content type");
        }
    }

    public String relativePath() {
        String extension = contentType.equals("image/png") ? ".png" : ".jpg";
        return complaintId + "/" + id + extension;
    }
}
