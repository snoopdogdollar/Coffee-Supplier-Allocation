package com.coffeeallocation.model;

import java.math.BigDecimal;
import java.util.Objects;

/** Immutable evidence from eligible reviews; the score is an exact weighted fraction. */
public record SupplierReviewPriority(long reviewCount, BigDecimal weightedSuccesses) {
    public static final int MINIMUM_REVIEWS = 5;
    public static final int QUALITY_WEIGHT = 40;
    public static final int QUANTITY_WEIGHT = 30;
    public static final int ON_TIME_WEIGHT = 30;

    public SupplierReviewPriority {
        Objects.requireNonNull(weightedSuccesses, "Weighted review successes are required.");
        if (reviewCount < 0 || weightedSuccesses.signum() < 0
                || weightedSuccesses.compareTo(BigDecimal.valueOf(reviewCount).multiply(BigDecimal.valueOf(100))) > 0) {
            throw new IllegalArgumentException("Invalid review evidence.");
        }
        weightedSuccesses = weightedSuccesses.stripTrailingZeros();
    }

    public static SupplierReviewPriority unrated() {
        return new SupplierReviewPriority(0, BigDecimal.ZERO);
    }

    public static SupplierReviewPriority fromSummary(SupplierHistory.Summary summary) {
        BigDecimal weighted = BigDecimal.valueOf(summary.qualityOkCount()).multiply(BigDecimal.valueOf(QUALITY_WEIGHT))
                .add(BigDecimal.valueOf(summary.quantityOkCount()).multiply(BigDecimal.valueOf(QUANTITY_WEIGHT)))
                .add(BigDecimal.valueOf(summary.onTimeOkCount()).multiply(BigDecimal.valueOf(ON_TIME_WEIGHT)));
        return new SupplierReviewPriority(summary.reviewCount(), weighted);
    }

    public boolean eligible() { return reviewCount >= MINIMUM_REVIEWS; }

    public int compareScoreTo(SupplierReviewPriority other) {
        if (!eligible() || !other.eligible()) {
            throw new IllegalStateException("Both suppliers need at least five eligible reviews.");
        }
        return weightedSuccesses.multiply(BigDecimal.valueOf(other.reviewCount))
                .compareTo(other.weightedSuccesses.multiply(BigDecimal.valueOf(reviewCount)));
    }
}
