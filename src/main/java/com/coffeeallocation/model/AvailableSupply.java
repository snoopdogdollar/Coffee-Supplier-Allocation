package com.coffeeallocation.model;

import java.math.BigDecimal;

public class AvailableSupply {

    private final long supplyId;
    private final long supplierId;
    private final String supplierName;
    private final BigDecimal remainingQuantity;
    private final BigDecimal unitPrice;
    private final SupplierReviewPriority reviewPriority;

    public AvailableSupply(
            long supplyId,
            long supplierId,
            String supplierName,
            BigDecimal remainingQuantity,
            BigDecimal unitPrice) {

        this(supplyId, supplierId, supplierName, remainingQuantity, unitPrice,
                SupplierReviewPriority.unrated());
    }

    public AvailableSupply(long supplyId, long supplierId, String supplierName,
            BigDecimal remainingQuantity, BigDecimal unitPrice, SupplierReviewPriority reviewPriority) {
        this.reviewPriority = java.util.Objects.requireNonNull(reviewPriority);
        this.supplyId = supplyId;
        this.supplierId = supplierId;
        this.supplierName = supplierName;
        this.remainingQuantity = remainingQuantity;
        this.unitPrice = unitPrice;
    }

    public long getSupplyId() {
        return supplyId;
    }

    public long getSupplierId() {
        return supplierId;
    }

    public String getSupplierName() {
        return supplierName;
    }

    public BigDecimal getRemainingQuantity() {
        return remainingQuantity;
    }

    public SupplierReviewPriority getReviewPriority() { return reviewPriority; }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }
}