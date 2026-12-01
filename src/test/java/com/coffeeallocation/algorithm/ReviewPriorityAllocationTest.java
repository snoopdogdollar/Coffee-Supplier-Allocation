package com.coffeeallocation.algorithm;

import com.coffeeallocation.model.*;
import com.coffeeallocation.service.SupplierRankingService;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReviewPriorityAllocationTest {
    private static AvailableSupply supply(long id, String price, long count, String weighted) {
        return new AvailableSupply(id, id, "S" + id, new BigDecimal("10"), new BigDecimal(price),
                new SupplierReviewPriority(count, new BigDecimal(weighted)));
    }
    private static List<Long> rank(AvailableSupply... supplies) {
        return PricePriority.rank(List.of(supplies)).stream().map(AvailableSupply::getSupplierId).toList();
    }
    @Test void cheaperAlwaysWinsEvenWithNoReviews() {
        assertEquals(List.of(1L,2L), rank(supply(2,"100",5,"500"),supply(1,"99",0,"0")));
    }
    @Test void qualifiedSupplierPrecedesFourPerfectReviews() {
        assertEquals(List.of(2L,1L), rank(supply(1,"100",4,"400"),supply(2,"100.00",5,"0")));
    }
    @Test void bothLimitedUseIdIgnoringProvisionalScoresAndCounts() {
        assertEquals(List.of(1L,2L), rank(supply(2,"100",4,"400"),supply(1,"100",0,"0")));
    }
    @Test void bothQualifiedUseScore() {
        assertEquals(List.of(2L,1L), rank(supply(1,"100",10,"700"),supply(2,"100",5,"450")));
    }
    @Test void equalQualifiedScoreUsesIdNotReviewCount() {
        assertEquals(List.of(1L,2L), rank(supply(2,"100",20,"1600"),supply(1,"100",5,"400")));
    }
    @Test void exactScoresAreComparedBeforeRounding() {
        assertEquals(List.of(2L,1L), rank(supply(1,"100",10000,"800000"),supply(2,"100",10000,"800010")));
    }
    @Test void fiveIsAnIndividualThresholdNotAGlobalRequirement() {
        assertEquals(List.of(2L,3L,1L,4L),rank(supply(4,"100",4,"400"),supply(3,"100",5,"350"),
                supply(1,"100",0,"0"),supply(2,"100",5,"500")));
    }
    @Test void sharedBatchPreservesEvidenceAndConsumesOneBalance() {
        var items=List.of(item(1,"12"),item(2,"9"),item(3,"8"));
        var preview=SharedSupplyAllocator.preview(items,Map.of(1L,List.of(supply(1,"100",0,"0"),supply(2,"100",5,"500"))));
        assertEquals(List.of(2L,1L),new ArrayList<>(preview.getItems().get(0).getAllocations().keySet()));
        assertEquals(new BigDecimal("10"),preview.getItems().get(0).getAllocations().get(2L));
        assertTrue(preview.getItems().get(1).getAllocations().isEmpty());
        assertEquals(new BigDecimal("8"),preview.getItems().get(2).getAllocations().get(1L));
        assertEquals(5,preview.findSupply(1,2).getReviewPriority().reviewCount());
    }
    @Test void shortageStillAllocatesNothing() {
        assertTrue(AllocationAlgorithm.preview(new BigDecimal("21"),
                List.of(supply(1,"100",0,"0"),supply(2,"100",5,"500"))).isEmpty());
    }
    @Test void rankingUsesSameFortyThirtyThirtyFormula() {
        var evidence=SupplierRankingService.allocationPriority(new SupplierHistory.Summary(1,"S",10,8,9,7,null,true));
        assertEquals(0,evidence.weightedSuccesses().compareTo(new BigDecimal("800")));
        assertTrue(evidence.eligible());
    }
    @Test void oldConstructorFallsBackToUnratedWithoutChangingIdOrdering() {
        var a=new AvailableSupply(1,1,"A",BigDecimal.TEN,BigDecimal.ONE);
        var b=new AvailableSupply(2,2,"B",BigDecimal.TEN,BigDecimal.ONE);
        assertEquals(List.of(1L,2L),rank(b,a));
    }
    @Test void rankingDoesNotMutateCallerList() {
        var a=supply(1,"100",0,"0");var b=supply(2,"100",5,"500");
        var original=new ArrayList<>(List.of(a,b));
        assertEquals(List.of(b,a),PricePriority.rank(original));assertEquals(List.of(a,b),original);
    }
    @Test void invalidEvidenceIsRejected() {
        assertThrows(IllegalArgumentException.class,()->new SupplierReviewPriority(-1,BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class,()->new SupplierReviewPriority(0,BigDecimal.ONE));
    }
    private static OpenDemandItem item(long id,String quantity) {
        return new OpenDemandItem(id,id,1,"Shop",1,"Coffee",new BigDecimal(quantity),"kg");
    }
}
