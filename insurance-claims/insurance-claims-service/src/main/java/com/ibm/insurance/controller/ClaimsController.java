package com.ibm.insurance.controller;

import com.ibm.insurance.dto.ClaimDTO;
import com.ibm.insurance.service.ClaimsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * ClaimsController
 *
 * REST API endpoints for insurance claims management.
 * Secured via OAuth 2.0 + JWT with role-based access control.
 *
 * Base URL: /api/v1/claims
 */
@RestController
@RequestMapping("/api/v1/claims")
@RequiredArgsConstructor
@Slf4j
public class ClaimsController {

    private final ClaimsService claimsService;

    /**
     * POST /api/v1/claims
     * File a new insurance claim.
     * Requires: ROLE_POLICYHOLDER or ROLE_AGENT
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('POLICYHOLDER', 'AGENT')")
    public ResponseEntity<ClaimDTO.ClaimResponse> fileClaim(
        @Valid @RequestBody ClaimDTO.ClaimRequest request
    ) {
        log.info("📥 POST /api/v1/claims | policyId={} | amount={} | type={}",
            request.getPolicyId(), request.getClaimAmount(), request.getClaimType());

        ClaimDTO.ClaimResponse response = claimsService.fileClaim(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /**
     * GET /api/v1/claims/{id}
     * Get claim by ID.
     * Requires: Any authenticated user
     */
    @GetMapping("/{id}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ClaimDTO.ClaimResponse> getClaimById(@PathVariable UUID id) {
        log.info("📤 GET /api/v1/claims/{}", id);
        return ResponseEntity.ok(claimsService.getClaimById(id));
    }

    /**
     * GET /api/v1/claims/my
     * Get all claims for authenticated policyholder (paginated).
     * Requires: ROLE_POLICYHOLDER
     */
    @GetMapping("/my")
    @PreAuthorize("hasRole('POLICYHOLDER')")
    public ResponseEntity<Page<ClaimDTO.ClaimResponse>> getMyClaims(
        @PageableDefault(size = 10, sort = "createdAt") Pageable pageable
    ) {
        return ResponseEntity.ok(claimsService.getMyClaims(pageable));
    }

    /**
     * PUT /api/v1/claims/{id}/approve
     * Approve a claim — adjudicators only.
     * Requires: ROLE_ADJUDICATOR
     */
    @PutMapping("/{id}/approve")
    @PreAuthorize("hasRole('ADJUDICATOR')")
    public ResponseEntity<ClaimDTO.ClaimResponse> approveClaim(
        @PathVariable UUID id,
        @RequestParam(required = false) String notes
    ) {
        log.info("✅ PUT /api/v1/claims/{}/approve", id);
        return ResponseEntity.ok(claimsService.approveClaim(id, notes));
    }

    /**
     * PUT /api/v1/claims/{id}/reject
     * Reject a claim — adjudicators only.
     * Requires: ROLE_ADJUDICATOR
     */
    @PutMapping("/{id}/reject")
    @PreAuthorize("hasRole('ADJUDICATOR')")
    public ResponseEntity<ClaimDTO.ClaimResponse> rejectClaim(
        @PathVariable UUID id,
        @RequestParam String reason
    ) {
        log.info("❌ PUT /api/v1/claims/{}/reject | reason={}", id, reason);
        return ResponseEntity.ok(claimsService.rejectClaim(id, reason));
    }

    /**
     * GET /api/v1/claims/health
     * Health check for Kubernetes liveness probe.
     */
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Insurance Claims Service is running ✅");
    }
}
