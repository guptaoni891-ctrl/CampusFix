package com.campusfix.service;

import com.campusfix.model.Category;
import com.campusfix.model.Complaint;
import com.campusfix.model.Status;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Finds the strongest unresolved match at the same location and in the same category. */
public final class DuplicateComplaintDetector {
    public static final double DEFAULT_THRESHOLD = 0.55;
    private static final Pattern WORD_SEPARATOR = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private final double threshold;

    public DuplicateComplaintDetector(double threshold) {
        if (!(threshold > 0.0 && threshold <= 1.0)) {
            throw new IllegalArgumentException("Duplicate similarity threshold must be greater than 0 and at most 1.");
        }
        this.threshold = threshold;
    }

    Optional<Complaint> find(String title, String description, String location, Category category,
                             List<Complaint> complaints) {
        String normalizedLocation = normalize(location);
        Set<String> draftKeywords = keywords(title, description);
        if (normalizedLocation.isEmpty() || draftKeywords.isEmpty()) return Optional.empty();

        Complaint best = null;
        double bestScore = 0.0;
        for (Complaint candidate : complaints) {
            if (candidate.getStatus() == Status.RESOLVED || candidate.getCategory() != category
                || !normalizedLocation.equals(normalize(candidate.getLocation()))) {
                continue;
            }
            double score = similarity(draftKeywords, keywords(candidate.getTitle(), candidate.getDescription()));
            if (score >= threshold && (best == null || score > bestScore
                || (score == bestScore && candidate.getId() < best.getId()))) {
                best = candidate;
                bestScore = score;
            }
        }
        return Optional.ofNullable(best);
    }

    private static String normalize(String value) {
        return WORD_SEPARATOR.matcher(value.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static Set<String> keywords(String title, String description) {
        String text = normalize(title + " " + description);
        return text.isEmpty() ? Set.of() : new HashSet<>(Arrays.asList(text.split(" ")));
    }

    private static double similarity(Set<String> first, Set<String> second) {
        Set<String> common = new HashSet<>(first);
        common.retainAll(second);
        int unique = first.size() + second.size() - common.size();
        return unique == 0 ? 0.0 : (double) common.size() / unique;
    }
}
