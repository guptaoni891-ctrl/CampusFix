package com.campusfix.model;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
public final class Complaint {
    private final int id;
    private final String studentId, title, description, location;
    private final Category category;
    private final Severity severity;
    private final LocalDateTime createdAt;
    private final List<ComplaintAttachment> attachments;
    private Status status;
    private String technicianId;
    private LocalDateTime updatedAt;
    public Complaint(int id,String studentId,String title,String description,String location, Category category,Severity severity,LocalDateTime createdAt,Status status,String technicianId,LocalDateTime updatedAt) {
        this(id, studentId, title, description, location, category, severity, createdAt, status,
            technicianId, updatedAt, List.of());
    }
    public Complaint(int id, String studentId, String title, String description, String location,
                     Category category, Severity severity, LocalDateTime createdAt, Status status,
                     String technicianId, LocalDateTime updatedAt, List<ComplaintAttachment> attachments) {
        this.id=id;this.studentId=Objects.requireNonNull(studentId);this.title=Objects.requireNonNull(title);
        this.description=Objects.requireNonNull(description);this.location=Objects.requireNonNull(location);
        this.category=Objects.requireNonNull(category);this.severity=Objects.requireNonNull(severity);
        this.createdAt=Objects.requireNonNull(createdAt);this.status=Objects.requireNonNull(status);
        this.technicianId=technicianId;this.updatedAt=Objects.requireNonNull(updatedAt);
        this.attachments = List.copyOf(attachments);
        if (this.attachments.stream().anyMatch(attachment -> attachment.complaintId() != id)) {
            throw new IllegalArgumentException("Attachment belongs to a different complaint");
        }
        if (this.attachments.stream().anyMatch(attachment ->
            attachment.evidenceType() != ComplaintAttachment.EvidenceType.BEFORE)) {
            throw new IllegalArgumentException("Repair photographs belong to the resolution event");
        }
    }
    public int getId(){return id;}
    public String getStudentId(){return studentId;}
    public String getTitle(){return title;}
    public String getDescription(){return description;}
    public String getLocation(){return location;}
    public Category getCategory(){return category;}
    public Severity getSeverity(){return severity;}
    public LocalDateTime getCreatedAt(){return createdAt;}
    public LocalDateTime getUpdatedAt(){return updatedAt;}
    public Status getStatus(){return status;}
    public String getTechnicianId(){return technicianId;}
    public List<ComplaintAttachment> getAttachments() { return attachments; }
    public void assignTo(String technicianId){assignTo(technicianId,LocalDateTime.now());}
    public void assignTo(String technicianId,LocalDateTime timestamp){
        this.technicianId=Objects.requireNonNull(technicianId);
        if(this.status==Status.OPEN)this.status=Status.ASSIGNED;
        this.updatedAt=Objects.requireNonNull(timestamp);
    }
    public void moveTo(Status status){moveTo(status,LocalDateTime.now());}
    public void moveTo(Status status,LocalDateTime timestamp){this.status=Objects.requireNonNull(status);this.updatedAt=Objects.requireNonNull(timestamp);}
    public void reopen(LocalDateTime timestamp) {
        if (status != Status.RESOLVED) throw new IllegalStateException("Only resolved complaints can be reopened.");
        moveTo(technicianId == null ? Status.OPEN : Status.ASSIGNED, timestamp);
    }
    public Complaint copy() {
        return new Complaint(id, studentId, title, description, location, category, severity, createdAt,
            status, technicianId, updatedAt, attachments);
    }
}
