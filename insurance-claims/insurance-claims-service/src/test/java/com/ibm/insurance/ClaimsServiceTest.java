package com.ibm.insurance;

import com.ibm.insurance.dto.ClaimDTO;
import com.ibm.insurance.exception.DuplicateClaimException;
import com.ibm.insurance.exception.InvalidPolicyException;
import com.ibm.insurance.kafka.ClaimEventProducer;
import com.ibm.insurance.model.InsuranceClaim;
import com.ibm.insurance.model.Policy;
import com.ibm.insurance.repository.InsuranceClaimRepository;
import com.ibm.insurance.service.ClaimsService;
import com.ibm.insurance.service.FraudDetectionService;
import com.ibm.insurance.service.PolicyService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ClaimsService Unit Tests")
class ClaimsServiceTest {

    @Mock private InsuranceClaimRepository claimRepository;
    @Mock private FraudDetectionService fraudDetectionService;
    @Mock private PolicyService policyService;
    @Mock private ClaimEventProducer claimEventProducer;
    @Mock private SecurityContext securityContext;
    @Mock private Authentication authentication;

    @InjectMocks private ClaimsService claimsService;

    private static final String CLAIMANT_ID = "user-456";

    @BeforeEach
    void setUp() {
        when(securityContext.getAuthentication()).thenReturn(authentication);
        when(authentication.getName()).thenReturn(CLAIMANT_ID);
        SecurityContextHolder.setContext(securityContext);
    }

    @Test
    @DisplayName("Should file claim successfully when policy is active and no duplicate")
    void shouldFileClaimSuccessfully() {
        ClaimDTO.ClaimRequest request = buildClaimRequest("50000.00");

        Policy activePolicy = Policy.builder()
            .policyId("POL-001")
            .coverageAmount(new BigDecimal("500000.00"))
            .startDate(LocalDate.now().minusMonths(3))
            .expiryDate(LocalDate.now().plusMonths(9))
            .status(Policy.PolicyStatus.ACTIVE)
            .build();

        InsuranceClaim savedClaim = InsuranceClaim.builder()
            .id(UUID.randomUUID())
            .policyId("POL-001")
            .claimantId(CLAIMANT_ID)
            .claimantName("Phani Varma")
            .claimantEmail("phani@example.com")
            .claimType(InsuranceClaim.ClaimType.HEALTH)
            .claimAmount(new BigDecimal("50000.00"))
            .status(InsuranceClaim.ClaimStatus.SUBMITTED)
            .fraudFlagged(false)
            .build();

        ClaimDTO.FraudAssessmentResult cleanResult = ClaimDTO.FraudAssessmentResult.builder()
            .claimId(savedClaim.getId())
            .fraudScore(new BigDecimal("0.10"))
            .flagged(false)
            .reason("NO_FRAUD_SIGNALS")
            .build();

        when(policyService.getPolicyById("POL-001")).thenReturn(activePolicy);
        when(claimRepository.existsByPolicyIdAndIncidentDateAndClaimType(any(), any(), any()))
            .thenReturn(false);
        when(claimRepository.save(any())).thenReturn(savedClaim);
        when(fraudDetectionService.assessClaim(any(), any())).thenReturn(cleanResult);
        doNothing().when(claimEventProducer).publishClaimSubmitted(any());

        ClaimDTO.ClaimResponse response = claimsService.fileClaim(request);

        assertThat(response).isNotNull();
        assertThat(response.getClaimantName()).isEqualTo("Phani Varma");
        assertThat(response.getFraudFlagged()).isFalse();
        assertThat(response.getMessage()).contains("Under review");

        verify(claimRepository, times(2)).save(any());
        verify(claimEventProducer).publishClaimSubmitted(any());
    }

    @Test
    @DisplayName("Should flag claim for fraud review when fraud score is high")
    void shouldFlagHighFraudScoreClaim() {
        ClaimDTO.ClaimRequest request = buildClaimRequest("150000.00");

        Policy activePolicy = Policy.builder()
            .policyId("POL-001")
            .coverageAmount(new BigDecimal("500000.00"))
            .startDate(LocalDate.now().minusDays(10)) // new policy
            .expiryDate(LocalDate.now().plusMonths(11))
            .status(Policy.PolicyStatus.ACTIVE)
            .build();

        InsuranceClaim savedClaim = InsuranceClaim.builder()
            .id(UUID.randomUUID())
            .policyId("POL-001")
            .claimantId(CLAIMANT_ID)
            .claimType(InsuranceClaim.ClaimType.HEALTH)
            .claimAmount(new BigDecimal("150000.00"))
            .status(InsuranceClaim.ClaimStatus.SUBMITTED)
            .fraudFlagged(false)
            .build();

        ClaimDTO.FraudAssessmentResult fraudResult = ClaimDTO.FraudAssessmentResult.builder()
            .claimId(savedClaim.getId())
            .fraudScore(new BigDecimal("0.85"))
            .flagged(true)
            .reason("CLAIM_TOO_SOON_AFTER_POLICY_START(10_days); HIGH_VALUE_CLAIM;")
            .build();

        when(policyService.getPolicyById(any())).thenReturn(activePolicy);
        when(claimRepository.existsByPolicyIdAndIncidentDateAndClaimType(any(), any(), any()))
            .thenReturn(false);
        when(claimRepository.save(any())).thenReturn(savedClaim);
        when(fraudDetectionService.assessClaim(any(), any())).thenReturn(fraudResult);
        doNothing().when(claimEventProducer).publishClaimSubmitted(any());

        ClaimDTO.ClaimResponse response = claimsService.fileClaim(request);

        assertThat(response).isNotNull();
        assertThat(response.getMessage()).contains("fraud review");
        verify(claimRepository, times(2)).save(any());
    }

    @Test
    @DisplayName("Should throw DuplicateClaimException for duplicate submission")
    void shouldThrowForDuplicateClaim() {
        ClaimDTO.ClaimRequest request = buildClaimRequest("30000.00");

        Policy activePolicy = Policy.builder()
            .policyId("POL-001")
            .coverageAmount(new BigDecimal("500000.00"))
            .startDate(LocalDate.now().minusMonths(6))
            .expiryDate(LocalDate.now().plusMonths(6))
            .status(Policy.PolicyStatus.ACTIVE)
            .build();

        when(policyService.getPolicyById(any())).thenReturn(activePolicy);
        when(claimRepository.existsByPolicyIdAndIncidentDateAndClaimType(any(), any(), any()))
            .thenReturn(true);

        assertThatThrownBy(() -> claimsService.fileClaim(request))
            .isInstanceOf(DuplicateClaimException.class)
            .hasMessageContaining("already exists");

        verify(claimRepository, never()).save(any());
    }

    @Test
    @DisplayName("Should throw InvalidPolicyException when policy is expired")
    void shouldThrowForExpiredPolicy() {
        ClaimDTO.ClaimRequest request = buildClaimRequest("20000.00");

        Policy expiredPolicy = Policy.builder()
            .policyId("POL-001")
            .coverageAmount(new BigDecimal("500000.00"))
            .startDate(LocalDate.now().minusYears(2))
            .expiryDate(LocalDate.now().minusDays(30))
            .status(Policy.PolicyStatus.EXPIRED)
            .build();

        when(policyService.getPolicyById(any())).thenReturn(expiredPolicy);

        assertThatThrownBy(() -> claimsService.fileClaim(request))
            .isInstanceOf(InvalidPolicyException.class)
            .hasMessageContaining("not active");
    }

    private ClaimDTO.ClaimRequest buildClaimRequest(String amount) {
        return ClaimDTO.ClaimRequest.builder()
            .policyId("POL-001")
            .claimantName("Phani Varma")
            .claimantEmail("phani@example.com")
            .claimType(InsuranceClaim.ClaimType.HEALTH)
            .claimAmount(new BigDecimal(amount))
            .incidentDate(LocalDate.now().minusDays(5))
            .incidentDescription("Medical emergency requiring hospitalization and surgery")
            .build();
    }
}
