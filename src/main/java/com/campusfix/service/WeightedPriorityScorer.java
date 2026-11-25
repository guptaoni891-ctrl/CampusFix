package com.campusfix.service;

import com.campusfix.model.Complaint;
import com.campusfix.model.Status;
import java.time.LocalDateTime;
import java.util.Objects;

/** Sorts complaints by selected priority with a small bonus for overdue work. */
public final class WeightedPriorityScorer implements PriorityScorer {
    private final SlaPolicy slaPolicy;

    public WeightedPriorityScorer() {
        this(new StandardSlaPolicy());
    }

    public WeightedPriorityScorer(SlaPolicy slaPolicy) {
        this.slaPolicy = Objects.requireNonNull(slaPolicy, "slaPolicy");
    }

    @Override
    public int score(Complaint complaint, LocalDateTime now) {
        return assess(complaint, now).score();
    }

    @Override
    public PriorityAssessment assess(Complaint complaint, LocalDateTime now) {
        Objects.requireNonNull(complaint, "complaint");
        Objects.requireNonNull(now, "now");
        int severityPoints = switch (complaint.getSeverity()) {
            case LOW -> 20;
            case MEDIUM -> 40;
            case HIGH -> 60;
            case CRITICAL -> 90;
        };
        LocalDateTime deadline = complaint.getCreatedAt().plus(slaPolicy.targetFor(complaint.getSeverity()));
        // Keep the student's chosen priority dominant. Overdue work only moves within its own level.
        int bonus = 0;
        if (complaint.getStatus() != Status.RESOLVED && now.isAfter(deadline)) bonus = 10;
        int total = severityPoints + bonus;
        String explanation = "Selected priority " + severityPoints + " + overdue bonus " + bonus
            + " = " + total + "/100.";
        return new PriorityAssessment(total, severityPoints, 0, 0, bonus, explanation);
    }
}
