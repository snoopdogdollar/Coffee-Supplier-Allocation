package com.coffeeallocation.algorithm;

import com.coffeeallocation.model.AvailableSupply;
import java.util.ArrayList;
import java.util.List;

public final class PricePriority {

    private PricePriority() {
    }

    public static List<AvailableSupply> rank(
            List<AvailableSupply> supplies) {

        List<AvailableSupply> ranked = new ArrayList<>(supplies);

        ranked.sort((left, right) -> {
            int byPrice = left.getUnitPrice().compareTo(right.getUnitPrice());
            if (byPrice != 0) return byPrice;
            var leftReviews = left.getReviewPriority();
            var rightReviews = right.getReviewPriority();
            int byEligibility = Boolean.compare(rightReviews.eligible(), leftReviews.eligible());
            if (byEligibility != 0) return byEligibility;
            if (leftReviews.eligible()) {
                int byScore = rightReviews.compareScoreTo(leftReviews);
                if (byScore != 0) return byScore;
            }
            // Review count is a threshold, not an additional tie-breaker.
            return Long.compare(left.getSupplierId(), right.getSupplierId());
        });

        return List.copyOf(ranked);
    }
}