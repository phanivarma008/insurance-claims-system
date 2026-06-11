package com.ibm.insurance.model;

import lombok.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Policy
 * Represents a cached insurance policy fetched from Oracle DB.
 * Serializable for Redis caching — TTL 30 minutes.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Policy implements Serializable {

    private String policyId;
    private String holderId;
    private String holderName;
    private String holderEmail;
    private PolicyType policyType;
    private BigDecimal coverageAmount;
    private BigDecimal premiumAmount;
    private LocalDate startDate;
    private LocalDate expiryDate;
    private PolicyStatus status;

    public boolean isActive() {
        return PolicyStatus.ACTIVE.equals(this.status)
            && LocalDate.now().isBefore(this.expiryDate);
    }

    public boolean coversClaimAmount(BigDecimal claimAmount) {
        return claimAmount.compareTo(this.coverageAmount) <= 0;
    }

    public enum PolicyType {
        HEALTH, AUTO, HOME, LIFE, TRAVEL, LIABILITY
    }

    public enum PolicyStatus {
        ACTIVE, EXPIRED, SUSPENDED, CANCELLED
    }
}
