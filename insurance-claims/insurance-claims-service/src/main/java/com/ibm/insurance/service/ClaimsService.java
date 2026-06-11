package com.ibm.insurance.service;

import com.ibm.insurance.dto.ClaimDTO;
import com.ibm.insurance.exception.ClaimNotFoundException;
import com.ibm.insurance.exception.DuplicateClaimException;
import com.ibm.insurance.exception.InvalidPolicyException;
import com.ibm.insurance.kafka.ClaimEventProducer;
import com.ibm.insurance.model.InsuranceClaim;
import com.ibm.insurance.model.Policy;
import com.ibm.insurance.repository.InsuranceClaimRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * ClaimsService
 *
 * Core business logic for insurance claims lifecycle:
 *   1. Validate policy eligibility
 *   2. Check for duplicate claims
 *   3. Persist claim to Oracle DB
 *   4. Run real-time fraud scoring
 *   5. Route to manual review if fraud-flagged
 *   6. Publish events to Kafka for downstream services
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ClaimsService {

    private final InsuranceClaimRepository claimRepository;
    private final FraudDetectionService fraudDetectionService;
    private final PolicyService policyService;
    private final ClaimEventProducer claimEventProducer;

    /**
     * File a new insurance claim.
     * Full lifecycle: validate → persist → fraud check → route → publish event.
     *
     * @param request claim filing request
     * @return ClaimResponse with ID, status, and fraud info
     */
    public ClaimDTO.ClaimResponse fileClaim(ClaimDTO.ClaimRequest request) {
        String claimantId = SecurityContextHolder.getContext()
            .getAuthentication().getName();

        log.info("📋 Filing claim | claimantId={} | policyId={} | amount={} | type={}",
            claimantId, request.getPolicyId(), request.getClaimAmount(), request.getClaimType());

        // Step 1: Validate policy — cached in Redis
        Policy policy = policyService.getPolicyById(request.getPolicyId());

        if (!policy.isActive()) {
            throw new InvalidPolicyException(
                "Policy " + request.getPolicyId() + " is not active. Status: " + policy.getStatus()
            );
        }

        if (!policy.coversClaimAmount(request.getClaimAmount())) {
            throw new InvalidPolicyException(
                "Claim amount $" + request.getClaimAmount() +
                " exceeds policy coverage of $" + policy.getCoverageAmount()
            );
        }

        // Step 2: Duplicate claim detection
        boolean isDuplicate = claimRepository.existsByPolicyIdAndIncidentDateAndClaimType(
            request.getPolicyId(),
            request.getIncidentDate(),
            request.getClaimType()
        );
        if (isDuplicate) {
            throw new DuplicateClaimException(
                "A claim already exists for policy " + request.getPolicyId() +
                " on incident date " + request.getIncidentDate()
            );
        }

        // Step 3: Persist claim to Oracle DB
        InsuranceClaim claim = InsuranceClaim.builder()
            .policyId(request.getPolicyId())
            .claimantId(claimantId)
            .claimantName(request.getClaimantName())
            .claimantEmail(request.getClaimantEmail())
            .claimType(request.getClaimType())
            .claimAmount(request.getClaimAmount())
            .incidentDate(request.getIncidentDate())
            .incidentDescription(request.getIncidentDescription())
            .supportingDocuments(request.getSupportingDocuments())
            .status(InsuranceClaim.ClaimStatus.SUBMITTED)
            .build();

        InsuranceClaim saved = claimRepository.save(claim);
        log.info("✅ Claim persisted | claimId={}", saved.getId());

        // Step 4: Real-time fraud assessment
        ClaimDTO.FraudAssessmentResult fraudResult = fraudDetectionService.assessClaim(
            saved, policy.getStartDate()
        );

        saved.setFraudScore(fraudResult.getFraudScore());
        saved.setFraudFlagged(fraudResult.getFlagged());

        // Step 5: Route based on fraud result
        if (fraudResult.getFlagged()) {
            saved.setStatus(InsuranceClaim.ClaimStatus.FRAUD_REVIEW);
            log.warn("🚨 Claim flagged for fraud review | claimId={} | score={} | reasons={}",
                saved.getId(), fraudResult.getFraudScore(), fraudResult.getReason());
        } else {
            saved.setStatus(InsuranceClaim.ClaimStatus.UNDER_REVIEW);
        }

        claimRepository.save(saved);

        // Step 6: Publish claim.submitted event to Kafka
        ClaimDTO.ClaimSubmittedEvent event = ClaimDTO.ClaimSubmittedEvent.builder()
            .claimId(saved.getId())
            .policyId(saved.getPolicyId())
            .claimantId(claimantId)
            .claimantEmail(saved.getClaimantEmail())
            .claimType(saved.getClaimType())
            .claimAmount(saved.getClaimAmount())
            .incidentDate(saved.getIncidentDate())
            .submittedAt(LocalDateTime.now())
            .build();

        claimEventProducer.publishClaimSubmitted(event);

        String message = fraudResult.getFlagged()
            ? "Claim submitted. Flagged for fraud review — our team will contact you within 2 business days."
            : "Claim submitted successfully. Under review by our adjudication team.";

        return mapToResponse(saved, message);
    }

    /**
     * Get claim by ID — cached in Redis.
     */
    @Transactional(readOnly = true)
    @Cacheable(value = "claims", key = "#claimId")
    public ClaimDTO.ClaimResponse getClaimById(UUID claimId) {
        log.info("🔍 Fetching claim | claimId={}", claimId);

        InsuranceClaim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new ClaimNotFoundException(
                "Claim not found with ID: " + claimId
            ));

        return mapToResponse(claim, null);
    }

    /**
     * Get all claims for authenticated claimant — paginated.
     */
    @Transactional(readOnly = true)
    public Page<ClaimDTO.ClaimResponse> getMyClaims(Pageable pageable) {
        String claimantId = SecurityContextHolder.getContext()
            .getAuthentication().getName();

        return claimRepository.findByClaimantId(claimantId, pageable)
            .map(c -> mapToResponse(c, null));
    }

    /**
     * Approve a claim — ROLE_ADJUDICATOR only.
     */
    @CacheEvict(value = "claims", key = "#claimId")
    public ClaimDTO.ClaimResponse approveClaim(UUID claimId, String notes) {
        InsuranceClaim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new ClaimNotFoundException("Claim not found: " + claimId));

        claim.setStatus(InsuranceClaim.ClaimStatus.APPROVED);
        claim.setApprovedAmount(claim.getClaimAmount());
        claim.setAdjudicatorNotes(notes);
        InsuranceClaim updated = claimRepository.save(claim);

        claimEventProducer.publishClaimApproved(claimId.toString(), claim.getClaimantEmail());
        log.info("✅ Claim approved | claimId={}", claimId);

        return mapToResponse(updated, "Claim approved. Payment will be processed within 3-5 business days.");
    }

    /**
     * Reject a claim — ROLE_ADJUDICATOR only.
     */
    @CacheEvict(value = "claims", key = "#claimId")
    public ClaimDTO.ClaimResponse rejectClaim(UUID claimId, String reason) {
        InsuranceClaim claim = claimRepository.findById(claimId)
            .orElseThrow(() -> new ClaimNotFoundException("Claim not found: " + claimId));

        claim.setStatus(InsuranceClaim.ClaimStatus.REJECTED);
        claim.setRejectionReason(reason);
        InsuranceClaim updated = claimRepository.save(claim);

        claimEventProducer.publishClaimRejected(claimId.toString(), claim.getClaimantEmail(), reason);
        log.info("❌ Claim rejected | claimId={} | reason={}", claimId, reason);

        return mapToResponse(updated, "Claim rejected: " + reason);
    }

    private ClaimDTO.ClaimResponse mapToResponse(InsuranceClaim claim, String message) {
        return ClaimDTO.ClaimResponse.builder()
            .id(claim.getId())
            .policyId(claim.getPolicyId())
            .claimantName(claim.getClaimantName())
            .claimantEmail(claim.getClaimantEmail())
            .claimType(claim.getClaimType())
            .claimAmount(claim.getClaimAmount())
            .approvedAmount(claim.getApprovedAmount())
            .status(claim.getStatus())
            .fraudFlagged(claim.getFraudFlagged())
            .fraudScore(claim.getFraudScore())
            .incidentDate(claim.getIncidentDate())
            .rejectionReason(claim.getRejectionReason())
            .message(message)
            .createdAt(claim.getCreatedAt())
            .updatedAt(claim.getUpdatedAt())
            .build();
    }
}
