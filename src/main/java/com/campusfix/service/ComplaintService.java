package com.campusfix.service;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.ComplaintAttachment.EvidenceType;
import com.campusfix.model.Role;
import com.campusfix.model.Severity;
import com.campusfix.model.Status;
import com.campusfix.model.Technician;
import com.campusfix.model.TicketEvent;
import com.campusfix.model.TicketEventType;
import com.campusfix.model.User;
import com.campusfix.persistence.InMemoryTicketEventRepository;
import com.campusfix.persistence.TicketEventRepository;
import com.campusfix.persistence.TicketRepository;
import com.campusfix.persistence.TicketRepository.PartialSaveException;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.stream.Collectors;

/** Application service for complaint workflows, authorization, and activity history. */
public final class ComplaintService {
    public static final int MAX_PHOTOS = 3;
    private final TicketRepository repository;
    private final TicketEventRepository eventRepository;
    private final UserDirectory directory;
    private final PriorityScorer scorer;
    private final Clock clock;
    private final SlaService slaService;
    private final TechnicianRecommendationService recommendationService;
    private final PhotoStorage photoStorage;
    private final DuplicateComplaintDetector duplicateDetector;
    private final List<TicketListener> listeners = new ArrayList<>();

    /** Backwards-compatible constructor used by tools that do not require durable event history. */
    public ComplaintService(TicketRepository repository, UserDirectory directory, PriorityScorer scorer) {
        this(repository, new InMemoryTicketEventRepository(), directory, scorer, Clock.systemDefaultZone());
    }

    public ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                            UserDirectory directory, PriorityScorer scorer) {
        this(repository, eventRepository, directory, scorer, Clock.systemDefaultZone());
    }

    public ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                            UserDirectory directory, PriorityScorer scorer, Clock clock) {
        this(repository, eventRepository, directory, scorer, clock, Path.of("data", "attachments"));
    }

    public ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                            UserDirectory directory, PriorityScorer scorer, Clock clock, Path attachmentDirectory) {
        this(repository, eventRepository, directory, scorer, clock, attachmentDirectory,
            new DuplicateComplaintDetector(DuplicateComplaintDetector.DEFAULT_THRESHOLD));
    }

    public ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                            UserDirectory directory, PriorityScorer scorer, Clock clock, Path attachmentDirectory,
                            DuplicateComplaintDetector duplicateDetector) {
        this(repository, eventRepository, directory, scorer, clock,
            new SlaService(new StandardSlaPolicy(), clock),
            new TechnicianRecommendationService(repository, directory, new KeywordSpecializationMatcher()),
            attachmentDirectory, duplicateDetector);
    }

    public ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                            UserDirectory directory, PriorityScorer scorer, Clock clock,
                            SlaService slaService,
                            TechnicianRecommendationService recommendationService) {
        this(repository, eventRepository, directory, scorer, clock, slaService, recommendationService,
            Path.of("data", "attachments"), new DuplicateComplaintDetector(DuplicateComplaintDetector.DEFAULT_THRESHOLD));
    }

    private ComplaintService(TicketRepository repository, TicketEventRepository eventRepository,
                             UserDirectory directory, PriorityScorer scorer, Clock clock,
                             SlaService slaService, TechnicianRecommendationService recommendationService,
                             Path attachmentDirectory, DuplicateComplaintDetector duplicateDetector) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository");
        this.directory = Objects.requireNonNull(directory, "directory");
        this.scorer = Objects.requireNonNull(scorer, "scorer");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.slaService = Objects.requireNonNull(slaService, "slaService");
        this.recommendationService = Objects.requireNonNull(recommendationService, "recommendationService");
        this.photoStorage = new PhotoStorage(attachmentDirectory);
        this.duplicateDetector = Objects.requireNonNull(duplicateDetector, "duplicateDetector");
    }

    public String persistenceMode() { return repository.mode(); }

    public void addListener(TicketListener listener) {
        listeners.add(Objects.requireNonNull(listener));
    }

    public int score(Complaint complaint) {
        return priorityFor(complaint).score();
    }

    public PriorityAssessment priorityFor(Complaint complaint) {
        return scorer.assess(Objects.requireNonNull(complaint, "complaint"), now());
    }

    public SlaAssessment slaFor(Complaint complaint) {
        Objects.requireNonNull(complaint, "complaint");
        return slaService.assess(complaint, reliableResolutionTimestamp(complaint).orElse(null));
    }

    public LocalDateTime slaDeadlineFor(Complaint complaint) {
        return slaService.deadlineFor(complaint);
    }

    public Optional<LocalDateTime> reliableResolutionTimestamp(Complaint complaint) {
        Objects.requireNonNull(complaint, "complaint");
        if (complaint.getStatus() != Status.RESOLVED) return Optional.empty();
        List<TicketEvent> history = eventRepository.findByComplaintId(complaint.getId());
        return resolutionTimestamp(complaint, history, lastReopeningId(history));
    }

    public record ResolutionReview(SlaAssessment sla, boolean reopened, long cycleId, boolean canConfirm) {}

    public ResolutionReview resolutionReview(Complaint complaint) {
        return resolutionReview(complaint, eventRepository.findByComplaintId(complaint.getId()));
    }

    public ResolutionReview resolutionReview(Complaint complaint, List<TicketEvent> history) {
        long reopeningId = lastReopeningId(history);
        boolean resolved = complaint.getStatus() == Status.RESOLVED;
        return new ResolutionReview(
            slaService.assess(complaint, resolutionTimestamp(complaint, history, reopeningId).orElse(null)),
            !resolved && reopeningId > 0, resolutionCycleId(history),
            resolved && !hasConfirmation(history, reopeningId));
    }

    public String assignedTechnicianName(Complaint complaint) {
        String id = complaint.getTechnicianId();
        if (id == null) return null;
        return directory.byId(id) instanceof Technician technician ? technician.getName() : id;
    }

    /** Supplies indicators for an already authorized complaint queue without loading image files. */
    public QueueDetails queueDetails(User actor, Complaint complaint) {
        complaint = requireTicket(complaint.getId());
        List<TicketEvent> history = historyForVisibleComplaint(actor, complaint);
        boolean hasEvidence = !complaint.getAttachments().isEmpty()
            || history.stream().anyMatch(event -> !event.getRepairPhotographs().isEmpty());
        return new QueueDetails(assignedTechnicianName(complaint), resolutionReview(complaint, history), hasEvidence);
    }

    public record QueueDetails(String technician, ResolutionReview resolution, boolean hasEvidence) {}

    public ComplaintReportDetails complaintReportDetails(User actor, Complaint complaint) {
        if (actor != null) complaint = requireTicket(complaint.getId());
        List<TicketEvent> history = actor == null ? eventRepository.findByComplaintId(complaint.getId())
            : historyForVisibleComplaint(actor, complaint);
        long attachmentCount = complaint.getAttachments().size();
        long reopeningCount = 0;
        TicketEvent latestFeedback = null;
        for (TicketEvent event : history) {
            attachmentCount += event.getRepairPhotographs().size();
            if (event.getEventType() == TicketEventType.TICKET_REOPENED) reopeningCount++;
            if (actor != null && actor.getRole() == Role.ADMIN && event.getRating() != null
                && (latestFeedback == null || latestFeedback.getEventId() < event.getEventId())) {
                latestFeedback = event;
            }
        }
        return new ComplaintReportDetails(assignedTechnicianName(complaint), resolutionReview(complaint, history).sla(),
            attachmentCount, latestFeedback == null ? null : latestFeedback.getRating(),
            history.isEmpty() ? null : reopeningCount);
    }

    public record ComplaintReportDetails(String technician, SlaAssessment sla, long attachmentCount,
                                         Integer feedbackRating, Long reopeningCount) {}

    private Optional<LocalDateTime> resolutionTimestamp(Complaint complaint, List<TicketEvent> history,
                                                        long reopeningId) {
        if (complaint.getStatus() != Status.RESOLVED) return Optional.empty();
        LocalDateTime evaluatedAt = now();
        var resolutions = history.stream()
            .filter(event -> event.getEventType() == TicketEventType.TICKET_RESOLVED)
            .filter(event -> event.getEventId() > reopeningId)
            .filter(event -> !event.getTimestamp().isBefore(complaint.getCreatedAt())
                && !event.getTimestamp().isAfter(evaluatedAt));
        // Reopened work must use its own completion. Keep the legacy first-cycle interpretation.
        if (reopeningId == 0) {
            return resolutions.map(TicketEvent::getTimestamp).min(LocalDateTime::compareTo);
        }
        return resolutions.filter(event -> event.getTimestamp().equals(complaint.getUpdatedAt()))
            .max(Comparator.comparingLong(TicketEvent::getEventId)).map(TicketEvent::getTimestamp);
    }

    private static long lastReopeningId(List<TicketEvent> history) {
        return history.stream().filter(event -> event.getEventType() == TicketEventType.TICKET_REOPENED)
            .mapToLong(TicketEvent::getEventId).max().orElse(0);
    }

    private static long resolutionCycleId(List<TicketEvent> history) {
        // Event IDs also distinguish cycles that share timestamps.
        return history.stream().filter(event -> event.getEventType() == TicketEventType.TICKET_RESOLVED
                || event.getEventType() == TicketEventType.TICKET_REOPENED)
            .mapToLong(TicketEvent::getEventId).max().orElse(0);
    }

    private static boolean hasConfirmation(List<TicketEvent> history, long reopeningId) {
        return history.stream().anyMatch(event -> event.getEventType() == TicketEventType.RESOLUTION_CONFIRMED
            && event.getEventId() > reopeningId);
    }

    public List<Complaint> visibleTo(User user) {
        requireUser(user);
        List<Complaint> visible = new ArrayList<>();
        for (Complaint complaint : repository.findAll()) {
            if (canView(user, complaint)) visible.add(complaint);
        }
        LocalDateTime evaluatedAt = now();
        visible.sort(Comparator.comparingInt((Complaint ticket) -> scorer.score(ticket, evaluatedAt))
            .reversed().thenComparing(Complaint::getCreatedAt));
        return List.copyOf(visible);
    }

    public List<Complaint> all() {
        return repository.findAll();
    }

    public Complaint get(User actor, int complaintId) {
        Complaint complaint = requireTicket(complaintId);
        requireCanView(actor, complaint);
        return complaint.copy();
    }

    public List<TicketEvent> eventsFor(User actor, int complaintId) {
        return historyForVisibleComplaint(actor, requireTicket(complaintId));
    }

    List<TicketEvent> historyForVisibleComplaint(User actor, Complaint complaint) {
        requireCanView(actor, complaint);
        return eventRepository.findByComplaintId(complaint.getId()).stream()
            .filter(event -> actor.getRole() != Role.TECHNICIAN
                || event.getEventType() != TicketEventType.RESOLUTION_CONFIRMED)
            .toList();
    }

    public synchronized void confirmResolution(User actor, int complaintId, long cycleId, int rating,
                                               String comment) {
        Complaint complaint = requireResolvedByReportingStudent(actor, complaintId);
        List<TicketEvent> history = requireCurrentCycle(complaintId, cycleId);
        if (hasConfirmation(history, lastReopeningId(history))) {
            throw new ValidationException("Feedback has already been submitted for this resolution.");
        }
        if (rating < 1 || rating > 5) {
            throw new ValidationException("Select a rating from 1 to 5.");
        }
        String note = comment == null || comment.isBlank() ? null : validatedNote(comment, 1, "Feedback comment");
        eventRepository.save(new TicketEvent(eventRepository.nextId(), complaintId, actor.getId(),
            TicketEventType.RESOLUTION_CONFIRMED, now(), note, null, List.of(), rating));
        notifyListeners(complaint, "RESOLUTION_CONFIRMED");
    }

    public synchronized void reopen(User actor, int complaintId, long cycleId, String reason) {
        Complaint resolved = requireResolvedByReportingStudent(actor, complaintId);
        requireCurrentCycle(complaintId, cycleId);
        String note = validatedNote(reason == null ? null : reason.strip(), 1, "Reopening reason");
        LocalDateTime timestamp = now();
        Complaint reopened = resolved.copy();
        reopened.reopen(timestamp);
        TicketEvent event = new TicketEvent(eventRepository.nextId(), complaintId, actor.getId(),
            TicketEventType.TICKET_REOPENED, timestamp, note);
        repository.saveReopening(resolved, reopened, event, eventRepository);
        notifyListeners(reopened, "REOPENED");
    }

    private Complaint requireResolvedByReportingStudent(User actor, int complaintId) {
        requireUser(actor);
        Complaint complaint = requireTicket(complaintId);
        if (actor.getRole() != Role.STUDENT || !complaint.getStudentId().equals(actor.getId())) {
            throw new ValidationException("Only the reporting student may review or reopen this complaint.");
        }
        if (complaint.getStatus() != Status.RESOLVED) {
            throw new ValidationException("Only resolved complaints can be confirmed or reopened.");
        }
        return complaint;
    }

    private List<TicketEvent> requireCurrentCycle(int complaintId, long cycleId) {
        List<TicketEvent> history = eventRepository.findByComplaintId(complaintId);
        if (resolutionCycleId(history) != cycleId) {
            throw new ValidationException("The resolution has changed. Open complaint details again.");
        }
        return history;
    }

    public record PhotoPreview(String filename, long sizeBytes, BufferedImage image) {}

    public PhotoPreview previewSelectedPhoto(User actor, Path source) {
        requireStudent(actor);
        return photoStorage.preview(source);
    }

    public PhotoPreview previewRepairPhoto(User actor, int complaintId, Path source) {
        requireStatusChange(actor, requireTicket(complaintId), Status.RESOLVED);
        return photoStorage.preview(source);
    }

    public Optional<BufferedImage> attachmentImage(User actor, int complaintId, UUID attachmentId) {
        Complaint complaint = requireTicket(complaintId);
        requireCanView(actor, complaint);
        var attachment = complaint.getAttachments().stream()
            .filter(photo -> photo.id().equals(attachmentId))
            .findFirst()
            .or(() -> eventRepository.findByComplaintId(complaintId).stream()
                .flatMap(event -> event.getRepairPhotographs().stream())
                .filter(photo -> photo.id().equals(attachmentId))
                .findFirst())
            .orElseThrow(() -> new ValidationException("Photograph not found on this complaint."));
        try {
            return Optional.of(photoStorage.read(attachment));
        } catch (IOException exception) {
            return Optional.empty();
        }
    }

    public Complaint create(User user, String title, String description, String location,
                            Category category, Severity severity) {
        return create(user, title, description, location, category, severity, List.of());
    }

    /** Writes a complaint directly for callers such as demo seeding and confirmed duplicate submissions. */
    public synchronized Complaint create(User user, String title, String description, String location,
                                         Category category, Severity severity, List<Path> photoSources) {
        validateSubmission(user, title, description, location, category, severity);
        return saveNewComplaint(user, title, description, location, category, severity, photoSources);
    }

    /** Details from the matched ticket are limited to its status unless the student can open it. */
    public record DuplicateWarning(Status status, Integer reference, String location, Category category) {}

    /** Saves an unmatched complaint. A returned warning leaves the complete draft unsaved. */
    public synchronized Optional<DuplicateWarning> submit(User user, String title, String description, String location,
                                                         Category category, Severity severity, List<Path> photoSources) {
        validateSubmission(user, title, description, location, category, severity);
        Optional<Complaint> match = duplicateDetector.find(title, description, location, category, repository.findAll());
        if (match.isPresent()) {
            Complaint complaint = match.get();
            return Optional.of(canView(user, complaint)
                ? new DuplicateWarning(complaint.getStatus(), complaint.getId(),
                    complaint.getLocation(), complaint.getCategory())
                : new DuplicateWarning(complaint.getStatus(), null, null, null));
        }
        saveNewComplaint(user, title, description, location, category, severity, photoSources);
        return Optional.empty();
    }

    private void validateSubmission(User user, String title, String description, String location,
                                    Category category, Severity severity) {
        requireStudent(user);
        if (title == null || title.trim().length() < 5 || title.trim().length() > 90) {
            throw new ValidationException("Title must contain 5-90 characters.");
        }
        if (description == null || description.trim().length() < 10 || description.trim().length() > 1000) {
            throw new ValidationException("Description must contain 10-1000 characters.");
        }
        if (location == null || location.trim().length() < 3 || location.trim().length() > 100) {
            throw new ValidationException("Location must contain 3-100 characters.");
        }
        if (category == null || severity == null) {
            throw new ValidationException("Select a category and severity.");
        }
    }

    private Complaint saveNewComplaint(User user, String title, String description, String location,
                                       Category category, Severity severity, List<Path> photoSources) {
        int id = repository.nextId();
        LocalDateTime timestamp = now();
        var attachments = photoStorage.store(id, photoSources, EvidenceType.BEFORE);
        Complaint complaint = new Complaint(
            id, user.getId(), title.trim(), description.trim(), location.trim(),
            category, severity, timestamp, Status.OPEN, null, timestamp, attachments);
        try {
            repository.saveWithActivity(complaint, newEvent(id, user, TicketEventType.TICKET_CREATED, timestamp, null),
                eventRepository);
        } catch (PartialSaveException failure) {
            // The complaint already references the original images in file mode.
            throw failure;
        } catch (RuntimeException failure) {
            throw photoStorage.discard(attachments, failure);
        }
        notifyListeners(complaint, "CREATED");
        return complaint;
    }

    public synchronized void assign(User actor, int ticketId, Technician technician) {
        requireUser(actor);
        if (actor.getRole() != Role.ADMIN) {
            throw new ValidationException("Only administrators may assign complaints.");
        }
        if (technician == null) throw new ValidationException("Select a technician.");
        if (!(directory.byId(technician.getId()) instanceof Technician)) {
            throw new ValidationException("Select a technician from the user directory.");
        }
        Complaint complaint = requireTicket(ticketId);
        if (!isAssignable(complaint)) {
            throw new ValidationException("Resolved complaints cannot be reassigned.");
        }
        String previousTechnicianId = complaint.getTechnicianId();
        if (technician.getId().equals(previousTechnicianId)) return;
        boolean reassignment = previousTechnicianId != null;
        LocalDateTime timestamp = now();
        complaint.assignTo(technician.getId(), timestamp);
        TicketEvent event = newEvent(ticketId, actor,
            reassignment ? TicketEventType.TECHNICIAN_REASSIGNED : TicketEventType.TECHNICIAN_ASSIGNED,
            timestamp, reassignment ? previousTechnicianId + "|" + technician.getId() : technician.getId());
        repository.saveWithActivity(complaint, event, eventRepository);
        notifyListeners(complaint, reassignment ? "REASSIGNED" : "ASSIGNED");
    }

    public boolean canAssign(User actor, Complaint complaint) {
        return actor != null && actor.getRole() == Role.ADMIN && isAssignable(complaint);
    }

    private static boolean isAssignable(Complaint complaint) {
        return complaint.getStatus() != Status.RESOLVED;
    }

    /** The next workflow action offered for a visible queue snapshot. Writes revalidate the persisted record. */
    public Status nextStatus(User actor, Complaint complaint) {
        return actor != null && actor.getRole() != Role.STUDENT && canView(actor, complaint)
            ? nextStatus(complaint.getStatus()) : null;
    }

    private static Status nextStatus(Status current) {
        return switch (current) {
            case ASSIGNED -> Status.IN_PROGRESS;
            case IN_PROGRESS -> Status.RESOLVED;
            case OPEN, RESOLVED -> null;
        };
    }

    public void changeStatus(User actor, int ticketId, Status target) {
        changeStatus(actor, ticketId, target, null);
    }

    public synchronized void changeStatus(User actor, int ticketId, Status target, String resolutionNote) {
        if (target == Status.RESOLVED) {
            resolve(actor, ticketId, resolutionNote, null, List.of());
            return;
        }
        requireUser(actor);
        if (target == null) throw new ValidationException("Select a target status.");
        Complaint complaint = requireTicket(ticketId);
        requireStatusChange(actor, complaint, target);
        String note = complaint.getStatus().name() + "|" + target.name();
        LocalDateTime timestamp = now();
        complaint.moveTo(target, timestamp);
        repository.saveWithActivity(complaint, newEvent(ticketId, actor, TicketEventType.STATUS_CHANGED, timestamp, note),
            eventRepository);
        notifyListeners(complaint, "STATUS_UPDATED");
    }

    public synchronized void resolve(User actor, int complaintId, String resolutionNote, String repairNote,
                                     List<Path> photoSources) {
        requireUser(actor);
        Complaint complaint = requireTicket(complaintId);
        requireStatusChange(actor, complaint, Status.RESOLVED);
        String note = validatedNote(resolutionNote, 10, "Resolution note");
        String repair = repairNote == null || repairNote.isBlank() ? null : validatedNote(repairNote, 1, "Repair note");
        var photos = photoStorage.store(complaintId, photoSources, EvidenceType.AFTER);
        try {
            LocalDateTime completedAt = now();
            TicketEvent event = new TicketEvent(eventRepository.nextId(), complaintId, actor.getId(), TicketEventType.TICKET_RESOLVED,
                completedAt, note, repair, photos);
            complaint.moveTo(Status.RESOLVED, completedAt);
            repository.saveResolution(complaint, event, eventRepository);
        } catch (RuntimeException failure) {
            throw photoStorage.discard(photos, failure);
        }
        notifyListeners(complaint, "STATUS_UPDATED");
    }

    private void requireStatusChange(User actor, Complaint complaint, Status target) {
        requireUser(actor);
        if (actor.getRole() == Role.STUDENT) {
            throw new ValidationException("Students cannot update complaint status.");
        }
        if (actor.getRole() == Role.TECHNICIAN && !actor.getId().equals(complaint.getTechnicianId())) {
            throw new ValidationException("You can update only tickets assigned to you.");
        }
        Status current = complaint.getStatus();
        if (nextStatus(current) != target) {
            throw new ValidationException("Invalid transition: " + current + " -> " + target
                + ". Follow ASSIGNED -> IN_PROGRESS -> RESOLVED.");
        }
    }

    public synchronized TicketEvent addComment(User actor, int ticketId, String comment) {
        requireUser(actor);
        Complaint complaint = requireTicket(ticketId);
        requireCanView(actor, complaint);
        String note = validatedNote(comment, 2, "Comment");
        TicketEvent event = appendEvent(complaint.getId(), actor, TicketEventType.COMMENT_ADDED, note);
        notifyListeners(complaint, "COMMENT_ADDED");
        return event;
    }

    public synchronized TicketEvent addProgressNote(User actor, int ticketId, String progressNote) {
        requireUser(actor);
        Complaint complaint = requireTicket(ticketId);
        if (actor.getRole() != Role.TECHNICIAN) {
            throw new ValidationException("Only technicians may add progress notes.");
        }
        if (!actor.getId().equals(complaint.getTechnicianId())) {
            throw new ValidationException("You can add progress notes only to tickets assigned to you.");
        }
        if (complaint.getStatus() == Status.RESOLVED) {
            throw new ValidationException("Resolved complaints cannot receive progress notes.");
        }
        String note = validatedNote(progressNote, 5, "Progress note");
        TicketEvent event = appendEvent(complaint.getId(), actor, TicketEventType.PROGRESS_UPDATED, note);
        notifyListeners(complaint, "PROGRESS_UPDATED");
        return event;
    }

    public Technician recommendTechnician() {
        Map<String, Long> workload = repository.findAll().stream()
            .filter(complaint -> complaint.getStatus() != Status.RESOLVED && complaint.getTechnicianId() != null)
            .collect(Collectors.groupingBy(Complaint::getTechnicianId, Collectors.counting()));
        return directory.technicians().stream()
            .min(Comparator.comparingLong(technician -> workload.getOrDefault(technician.getId(), 0L)))
            .orElse(null);
    }

    public List<TechnicianRecommendation> recommendTechnicians(User actor, int ticketId) {
        requireUser(actor);
        if (actor.getRole() != Role.ADMIN) {
            throw new ValidationException("Only administrators may request technician recommendations.");
        }
        Complaint complaint = requireTicket(ticketId);
        if (!isAssignable(complaint)) {
            throw new ValidationException("Resolved complaints do not need technician recommendations.");
        }
        return recommendationService.recommendationsFor(complaint);
    }

    public long overdueCount(User actor) {
        requireUser(actor);
        return visibleTo(actor).stream().map(this::slaFor)
            .filter(assessment -> assessment.status() == SlaStatus.OVERDUE).count();
    }

    public List<Complaint> urgentQueue() {
        PriorityQueue<Complaint> queue = new PriorityQueue<>(
            Comparator.comparingInt(this::score).reversed().thenComparing(Complaint::getCreatedAt));
        repository.findAll().stream()
            .filter(complaint -> complaint.getStatus() != Status.RESOLVED)
            .forEach(queue::add);
        List<Complaint> result = new ArrayList<>();
        while (!queue.isEmpty()) result.add(queue.remove());
        return result;
    }

    private Complaint requireTicket(int id) {
        return repository.findById(id)
            .orElseThrow(() -> new ValidationException("Complaint #" + id + " not found."));
    }

    private void requireCanView(User actor, Complaint complaint) {
        requireUser(actor);
        if (!canView(actor, complaint)) {
            throw new ValidationException("You are not authorized to view or update this complaint.");
        }
    }

    private boolean canView(User user, Complaint complaint) {
        return switch (user.getRole()) {
            case ADMIN -> true;
            case STUDENT -> complaint.getStudentId().equals(user.getId());
            case TECHNICIAN -> user.getId().equals(complaint.getTechnicianId());
        };
    }

    private void requireUser(User user) {
        if (user == null) throw new ValidationException("A signed-in user is required.");
    }

    private void requireStudent(User user) {
        requireUser(user);
        if (user.getRole() != Role.STUDENT) {
            throw new ValidationException("Only students can register complaints.");
        }
    }

    private String validatedNote(String value, int minimumLength, String label) {
        if (value == null || value.trim().length() < minimumLength || value.trim().length() > 1000) {
            throw new ValidationException(label + " must contain " + minimumLength + "-1000 characters.");
        }
        return value.trim();
    }

    private synchronized TicketEvent appendEvent(int complaintId, User actor, TicketEventType type, String note) {
        TicketEvent event = newEvent(complaintId, actor, type, now(), note);
        eventRepository.save(event);
        return event;
    }

    private TicketEvent newEvent(int complaintId, User actor, TicketEventType type, LocalDateTime timestamp, String note) {
        return new TicketEvent(eventRepository.nextId(), complaintId, actor.getId(), type, timestamp, note);
    }

    LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private void notifyListeners(Complaint complaint, String action) {
        for (TicketListener listener : listeners) listener.onTicketChanged(complaint.copy(), action);
    }
}
