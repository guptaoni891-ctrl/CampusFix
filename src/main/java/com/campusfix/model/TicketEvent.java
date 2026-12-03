package com.campusfix.model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/** Immutable audit event associated with one complaint. */
public final class TicketEvent {
    private final long eventId;
    private final int complaintId;
    private final String actorId;
    private final TicketEventType eventType;
    private final LocalDateTime timestamp;
    private final String note;
    private final String repairNote;
    private final List<ComplaintAttachment> repairPhotographs;
    private final Integer rating;

    public TicketEvent(long eventId, int complaintId, String actorId, TicketEventType eventType,
                       LocalDateTime timestamp, String note) {
        this(eventId, complaintId, actorId, eventType, timestamp, note, null, List.of(), null);
    }

    public TicketEvent(long eventId, int complaintId, String actorId, TicketEventType eventType,
                       LocalDateTime timestamp, String note, String repairNote,
                       List<ComplaintAttachment> repairPhotographs) {
        this(eventId, complaintId, actorId, eventType, timestamp, note, repairNote, repairPhotographs, null);
    }

    public TicketEvent(long eventId, int complaintId, String actorId, TicketEventType eventType,
                       LocalDateTime timestamp, String note, String repairNote,
                       List<ComplaintAttachment> repairPhotographs, Integer rating) {
        if (eventId <= 0) throw new IllegalArgumentException("Event ID must be positive.");
        if (complaintId <= 0) throw new IllegalArgumentException("Complaint ID must be positive.");
        if (actorId == null || actorId.isBlank()) throw new IllegalArgumentException("Event actor is required.");
        this.eventId = eventId;
        this.complaintId = complaintId;
        this.actorId = actorId;
        this.eventType = Objects.requireNonNull(eventType, "eventType");
        this.timestamp = Objects.requireNonNull(timestamp, "timestamp");
        this.note = note == null || note.isBlank() ? null : note;
        this.repairNote = repairNote == null || repairNote.isBlank() ? null : repairNote;
        this.repairPhotographs = List.copyOf(repairPhotographs);
        this.rating = rating;
        if (eventType == TicketEventType.RESOLUTION_CONFIRMED) {
            if (rating == null || rating < 1 || rating > 5) {
                throw new IllegalArgumentException("Resolution feedback requires a rating from 1 to 5.");
            }
        } else if (rating != null) {
            throw new IllegalArgumentException("Rating requires a resolution confirmation event.");
        }
        if (eventType != TicketEventType.TICKET_RESOLVED
            && (this.repairNote != null || !this.repairPhotographs.isEmpty())) {
            throw new IllegalArgumentException("Repair evidence requires a resolution event");
        }
        if (this.repairPhotographs.stream().anyMatch(photo -> photo.complaintId() != complaintId
            || photo.evidenceType() != ComplaintAttachment.EvidenceType.AFTER)) {
            throw new IllegalArgumentException("Invalid repair photograph for this complaint");
        }
    }

    public long getEventId() { return eventId; }
    public int getComplaintId() { return complaintId; }
    public String getActorId() { return actorId; }
    public TicketEventType getEventType() { return eventType; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public String getNote() { return note; }
    public String getRepairNote() { return repairNote; }
    public List<ComplaintAttachment> getRepairPhotographs() { return repairPhotographs; }
    public Integer getRating() { return rating; }
}
