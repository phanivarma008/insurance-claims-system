package com.ibm.insurance.dto;

import com.ibm.insurance.model.InsuranceClaim;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Data Transfer Objects for Insurance Claims API
 */
public class ClaimDTO {

    /**
     * Request DTO — submitted by policyholder to file a claim
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClaimRequest {

        @NotBlank(message = "Policy ID is required")
        private String policyId;

        @NotBlank(message = "Claimant name is required")
        private String claimantName;

        @NotBlank(message = "Claimant email is required")
        @Email(message = "Invalid email format")
        private String claimantEmail;

        @NotNull(message = "Claim type is required")
        private InsuranceClaim.ClaimType claimType;

        @NotNull(message = "Claim amount is required")
        @DecimalMin(value = "100.00", message = "Minimum claim amount is $100")
        @DecimalMax(value = "10000000.00", message = "Maximum claim amount is $10,000,000")
        private BigDecimal claimAmount;

        @NotNull(message = "Incident date is required")
        @PastOrPresent(message = "Incident date cannot be in the future")
        private LocalDate incidentDate;

        @NotBlank(message = "Incident description is required")
        @Size(min = 20, max = 2000, message = "Description must be between 20 and 2000 characters")
        private String incidentDescription;

        private String supportingDocuments;
    }

    /**
     * Response DTO — returned after claim submission or status check
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClaimResponse {
        private UUID id;
        private String policyId;
        private String claimantName;
        private String claimantEmail;
        private InsuranceClaim.ClaimType claimType;
        private BigDecimal claimAmount;
        private BigDecimal approvedAmount;
        private InsuranceClaim.ClaimStatus status;
        private Boolean fraudFlagged;
        private BigDecimal fraudScore;
        private LocalDate incidentDate;
        private String rejectionReason;
        private String message;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    /**
     * Kafka Event DTO — published on claim.submitted topic
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ClaimSubmittedEvent {
        private UUID claimId;
        private String policyId;
        private String claimantId;
        private String claimantEmail;
        private InsuranceClaim.ClaimType claimType;
        private BigDecimal claimAmount;
        private LocalDate incidentDate;
        private LocalDateTime submittedAt;
        private String eventType = "CLAIM_SUBMITTED";
    }

    /**
     * Fraud Assessment Result DTO — returned by Fraud Detection Service
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FraudAssessmentResult {
        private UUID claimId;
        private BigDecimal fraudScore;    // 0.0 = clean, 1.0 = definite fraud
        private Boolean flagged;
        private String reason;
    }
}
