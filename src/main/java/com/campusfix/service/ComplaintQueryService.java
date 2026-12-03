package com.campusfix.service;

import com.campusfix.model.Complaint;
import com.campusfix.model.Status;
import com.campusfix.model.User;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/** Applies reusable filtering and sorting rules outside Swing components. */
public final class ComplaintQueryService {
    private final ComplaintService complaintService;

    public ComplaintQueryService(ComplaintService complaintService) {
        this.complaintService = Objects.requireNonNull(complaintService, "complaintService");
    }

    public List<Complaint> query(User actor, ComplaintFilter filter, ComplaintSort sort) {
        return apply(complaintService.visibleTo(actor), filter, sort);
    }

    public List<Complaint> apply(List<Complaint> source, ComplaintFilter filter, ComplaintSort sort) {
        Objects.requireNonNull(source, "source");
        ComplaintFilter criteria = filter == null ? ComplaintFilter.none() : filter;
        ComplaintSort ordering = sort == null ? ComplaintSort.PRIORITY_DESC : sort;
        return source.stream()
            .filter(complaint -> matches(complaint, criteria))
            .sorted(comparator(ordering))
            .map(Complaint::copy)
            .toList();
    }

    /** Finds matching IDs in an already authorized queue without changing its order or copying tickets. */
    public static Set<Integer> matchingQueueIds(List<Complaint> source, Status status, String searchText) {
        String search = normalizedSearch(searchText);
        return source.stream().filter(complaint -> matchesQueue(complaint, status, search))
            .map(Complaint::getId).collect(Collectors.toUnmodifiableSet());
    }

    private boolean matches(Complaint complaint, ComplaintFilter filter) {
        if (!matchesQueue(complaint, filter.status(), normalizedSearch(filter.searchText()))) return false;
        if (filter.severity() != null && complaint.getSeverity() != filter.severity()) return false;
        if (filter.category() != null && complaint.getCategory() != filter.category()) return false;
        LocalDate created = complaint.getCreatedAt().toLocalDate();
        if (filter.createdFrom() != null && created.isBefore(filter.createdFrom())) return false;
        if (filter.createdTo() != null && created.isAfter(filter.createdTo())) return false;
        if (filter.slaStatus() != null
            && complaintService.slaFor(complaint).status() != filter.slaStatus()) return false;
        if (filter.technicianId() != null) {
            if (ComplaintFilter.UNASSIGNED.equals(filter.technicianId())) {
                if (complaint.getTechnicianId() != null) return false;
            } else if (!filter.technicianId().equals(complaint.getTechnicianId())) {
                return false;
            }
        }
        return true;
    }

    private static String normalizedSearch(String search) {
        return search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean matchesQueue(Complaint complaint, Status status, String search) {
        if (status != null && complaint.getStatus() != status) return false;
        if (search.isEmpty()) return true;
        String text = (complaint.getId() + " " + complaint.getTitle() + " " + complaint.getLocation()
            + " " + complaint.getCategory().name()).toLowerCase(Locale.ROOT);
        return text.contains(search);
    }

    private Comparator<Complaint> comparator(ComplaintSort sort) {
        return switch (sort) {
            case PRIORITY_DESC -> Comparator.comparing(complaintService::priorityFor).reversed()
                .thenComparing(Complaint::getCreatedAt);
            case CREATED_NEWEST -> Comparator.comparing(Complaint::getCreatedAt).reversed()
                .thenComparingInt(Complaint::getId);
            case DEADLINE_EARLIEST -> Comparator.comparing(complaintService::slaDeadlineFor)
                .thenComparingInt(Complaint::getId);
            case STATUS -> Comparator.comparing(Complaint::getStatus)
                .thenComparing(complaintService::priorityFor, Comparator.reverseOrder());
        };
    }
}
