package com.ibm.insurance.repository;

import com.ibm.insurance.model.InsuranceClaim;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * InsuranceClaimRepository
 * JPA data access for insurance_claims table in Oracle DB.
 */
@Repository
public interface InsuranceClaimRepository extends JpaRepository<InsuranceClaim, UUID> {

    // Find claims by policy
    Page<InsuranceClaim> findByPolicyId(String policyId, Pageable pageable);

    // Find claims by claimant
    Page<InsuranceClaim> findByClaimantId(String claimantId, Pageable pageable);

    // Find by status
    Page<InsuranceClaim> findByStatus(InsuranceClaim.ClaimStatus status, Pageable pageable);

    // Find fraud-flagged claims pending review
    List<InsuranceClaim> findByFraudFlaggedTrueAndStatus(InsuranceClaim.ClaimStatus status);

    // High-value claims for manual review
    @Query("SELECT c FROM InsuranceClaim c WHERE c.claimAmount >= :threshold " +
           "AND c.status = 'UNDER_REVIEW' ORDER BY c.claimAmount DESC")
    List<InsuranceClaim> findHighValuePendingClaims(@Param("threshold") BigDecimal threshold);

    // Claims filed in date range — used for analytics/reporting
    @Query("SELECT c FROM InsuranceClaim c WHERE c.incidentDate BETWEEN :start AND :end")
    List<InsuranceClaim> findByIncidentDateRange(
        @Param("start") LocalDate start,
        @Param("end") LocalDate end
    );

    // Count active claims per policy — fraud signal
    @Query("SELECT COUNT(c) FROM InsuranceClaim c WHERE c.policyId = :policyId " +
           "AND c.status NOT IN ('REJECTED', 'CLOSED') " +
           "AND c.createdAt >= CURRENT_TIMESTAMP - 365")
    long countActiveClaimsInLastYear(@Param("policyId") String policyId);

    // Analytics: total approved amount per claim type
    @Query("SELECT c.claimType, SUM(c.approvedAmount) FROM InsuranceClaim c " +
           "WHERE c.status = 'PAID' GROUP BY c.claimType")
    List<Object[]> getTotalApprovedByClaimType();

    // Check duplicate claim within 30 days for same incident
    boolean existsByPolicyIdAndIncidentDateAndClaimType(
        String policyId,
        LocalDate incidentDate,
        InsuranceClaim.ClaimType claimType
    );
}
