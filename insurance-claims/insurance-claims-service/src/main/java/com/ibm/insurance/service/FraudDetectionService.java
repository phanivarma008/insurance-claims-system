package com.ibm.insurance.service;

import com.ibm.insurance.dto.ClaimDTO;
import com.ibm.insurance.model.InsuranceClaim;
import com.ibm.insurance.repository.InsuranceClaimRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * FraudDetectionService
 *
 * Real-time rule-based fraud scoring engine.
 * Evaluates every claim before adjudication by checking:
 *
 *   1. Claim frequency   — multiple claims in short period
 *   2. Amount anomaly    — claim amount vs coverage ratio
 *   3. Incident timing   — incident shortly after policy start
 *   4. Duplicate check   — same incident, policy, and type
 *   5. High-value flag   — claims above threshold auto-reviewed
 *
 * Returns a fraud score from 0.0 (clean) to 1.0 (highly suspicious).
 * Claims scoring > 0.7 are flagged and routed to manual review.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FraudDetectionService {

    private final InsuranceClaimRepository claimRepository;

    private static final BigDecimal FRAUD_FLAG_THRESHOLD    = new BigDecimal("0.70");
    private static final BigDecimal HIGH_VALUE_THRESHOLD    = new BigDecimal("100000.00");
    private static final int        FREQUENCY_WINDOW_MONTHS = 12;

    /**
     * Assess fraud risk for a new claim.
     *
     * @param claim   the newly submitted claim
     * @param policyStartDate when the policy was activated
     * @return FraudAssessmentResult with score, flag, and reason
     */
    public ClaimDTO.FraudAssessmentResult assessClaim(
        InsuranceClaim claim,
        LocalDate policyStartDate
    ) {
        log.info("🔍 Running fraud assessment | claimId={} | amount={} | type={}",
            claim.getId(), claim.getClaimAmount(), claim.getClaimType());

        BigDecimal fraudScore = BigDecimal.ZERO;
        StringBuilder reasons = new StringBuilder();

        // ── Rule 1: Claim Frequency ──────────────────────────────────
        // More than 2 active claims on same policy in last 12 months → high risk
        long activeClaims = claimRepository.countActiveClaimsInLastYear(claim.getPolicyId());
        if (activeClaims >= 3) {
            fraudScore = fraudScore.add(new BigDecimal("0.40"));
            reasons.append("HIGH_FREQUENCY_CLAIMS(").append(activeClaims).append("); ");
            log.warn("⚠️ High claim frequency | policyId={} | count={}", claim.getPolicyId(), activeClaims);
        } else if (activeClaims == 2) {
            fraudScore = fraudScore.add(new BigDecimal("0.20"));
            reasons.append("MODERATE_FREQUENCY_CLAIMS; ");
        }

        // ── Rule 2: New Policy + Immediate Claim ─────────────────────
        // Claim filed within 30 days of policy start → suspicious
        long daysSincePolicyStart = ChronoUnit.DAYS.between(
            policyStartDate, claim.getIncidentDate()
        );
        if (daysSincePolicyStart < 30) {
            fraudScore = fraudScore.add(new BigDecimal("0.30"));
            reasons.append("CLAIM_TOO_SOON_AFTER_POLICY_START(")
                   .append(daysSincePolicyStart).append("_days); ");
            log.warn("⚠️ Claim filed {} days after policy start | claimId={}", daysSincePolicyStart, claim.getId());
        }

        // ── Rule 3: High Value Claim ──────────────────────────────────
        // Claims above $100,000 require additional scrutiny
        if (claim.getClaimAmount().compareTo(HIGH_VALUE_THRESHOLD) > 0) {
            fraudScore = fraudScore.add(new BigDecimal("0.15"));
            reasons.append("HIGH_VALUE_CLAIM($").append(claim.getClaimAmount()).append("); ");
        }

        // ── Rule 4: Duplicate Claim Detection ────────────────────────
        // Same policy + same incident date + same type = likely duplicate
        boolean isDuplicate = claimRepository.existsByPolicyIdAndIncidentDateAndClaimType(
            claim.getPolicyId(),
            claim.getIncidentDate(),
            claim.getClaimType()
        );
        if (isDuplicate) {
            fraudScore = fraudScore.add(new BigDecimal("0.50"));
            reasons.append("DUPLICATE_CLAIM_DETECTED; ");
            log.warn("⚠️ Duplicate claim detected | policyId={} | date={}", claim.getPolicyId(), claim.getIncidentDate());
        }

        // ── Rule 5: Round Number Amount ───────────────────────────────
        // Perfectly round amounts (e.g. 50000.00) are a mild fraud signal
        BigDecimal remainder = claim.getClaimAmount()
            .remainder(new BigDecimal("1000"))
            .abs();
        if (remainder.compareTo(BigDecimal.ZERO) == 0
            && claim.getClaimAmount().compareTo(new BigDecimal("5000")) > 0) {
            fraudScore = fraudScore.add(new BigDecimal("0.05"));
            reasons.append("ROUND_AMOUNT_SIGNAL; ");
        }

        // Cap at 1.0
        if (fraudScore.compareTo(BigDecimal.ONE) > 0) {
            fraudScore = BigDecimal.ONE;
        }
        fraudScore = fraudScore.setScale(2, RoundingMode.HALF_UP);

        boolean flagged = fraudScore.compareTo(FRAUD_FLAG_THRESHOLD) >= 0;
        String reason = reasons.length() > 0 ? reasons.toString().trim() : "NO_FRAUD_SIGNALS";

        log.info("✅ Fraud assessment complete | claimId={} | score={} | flagged={}",
            claim.getId(), fraudScore, flagged);

        return ClaimDTO.FraudAssessmentResult.builder()
            .claimId(claim.getId())
            .fraudScore(fraudScore)
            .flagged(flagged)
            .reason(reason)
            .build();
    }
}
