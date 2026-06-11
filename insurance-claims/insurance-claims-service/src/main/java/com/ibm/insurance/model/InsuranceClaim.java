package com.ibm.insurance.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * InsuranceClaim Entity
 * Represents an insurance claim submitted by a policyholder.
 * Persisted to Oracle DB.
 */
@Entity
@Table(name = "insurance_claims", indexes = {
    @Index(name = "idx_policy_id",    columnList = "policy_id"),
    @Index(name = "idx_claim_status", columnList = "status"),
    @Index(name = "idx_claimant_id",  columnList = "claimant_id"),
    @Index(name = "idx_created_at",   columnList = "created_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InsuranceClaim {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "policy_id", nullable = false)
    private String policyId;

    @Column(name = "claimant_id", nullable = false)
    private String claimantId;

    @Column(name = "claimant_name", nullable = false)
    private String claimantName;

    @Column(name = "claimant_email", nullable = false)
    private String claimantEmail;

    @Column(name = "claim_type", nullable = false)
    @Enumerated(EnumType.STRING)
    private ClaimType claimType;

    @Column(name = "claim_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal claimAmount;

    @Column(name = "incident_date", nullable = false)
    private LocalDate incidentDate;

    @Column(name = "incident_description", columnDefinition = "CLOB")
    private String incidentDescription;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private ClaimStatus status = ClaimStatus.SUBMITTED;

    @Column(name = "fraud_score", precision = 5, scale = 2)
    private BigDecimal fraudScore;

    @Column(name = "fraud_flagged")
    @Builder.Default
    private Boolean fraudFlagged = false;

    @Column(name = "adjudicator_notes", columnDefinition = "CLOB")
    private String adjudicatorNotes;

    @Column(name = "approved_amount", precision = 15, scale = 2)
    private BigDecimal approvedAmount;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "supporting_documents")
    private String supportingDocuments; // S3 keys comma-separated

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version")
    private Long version;

    public enum ClaimType {
        HEALTH, AUTO, HOME, LIFE, TRAVEL, LIABILITY
    }

    public enum ClaimStatus {
        SUBMITTED,
        FRAUD_REVIEW,
        UNDER_REVIEW,
        APPROVED,
        REJECTED,
        PAID,
        CLOSED
    }
}
