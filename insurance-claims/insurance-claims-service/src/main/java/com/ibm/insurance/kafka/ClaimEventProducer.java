package com.ibm.insurance.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ibm.insurance.dto.ClaimDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * ClaimEventProducer
 *
 * Publishes claim lifecycle events to Kafka topics.
 * Events consumed by:
 *   - Adjudication Service  ← claim.submitted
 *   - Notification Service  ← claim.approved, claim.rejected
 *   - Audit Service         ← all events
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ClaimEventProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    @Value("${kafka.topics.claim-submitted}")
    private String claimSubmittedTopic;

    @Value("${kafka.topics.claim-approved}")
    private String claimApprovedTopic;

    @Value("${kafka.topics.claim-rejected}")
    private String claimRejectedTopic;

    public void publishClaimSubmitted(ClaimDTO.ClaimSubmittedEvent event) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            kafkaTemplate.send(claimSubmittedTopic, event.getClaimId().toString(), payload)
                .whenComplete((result, ex) -> {
                    if (ex == null) {
                        log.info("✅ Published CLAIM_SUBMITTED | claimId={} | partition={} | offset={}",
                            event.getClaimId(),
                            result.getRecordMetadata().partition(),
                            result.getRecordMetadata().offset());
                    } else {
                        log.error("❌ Failed CLAIM_SUBMITTED | claimId={}", event.getClaimId(), ex);
                    }
                });
        } catch (JsonProcessingException e) {
            log.error("❌ Serialization error | claimId={}", event.getClaimId(), e);
            throw new RuntimeException("Failed to serialize claim event", e);
        }
    }

    public void publishClaimApproved(String claimId, String claimantEmail) {
        String payload = String.format(
            "{\"claimId\":\"%s\",\"claimantEmail\":\"%s\",\"eventType\":\"CLAIM_APPROVED\"}",
            claimId, claimantEmail
        );
        kafkaTemplate.send(claimApprovedTopic, claimId, payload)
            .whenComplete((result, ex) -> {
                if (ex == null) log.info("✅ Published CLAIM_APPROVED | claimId={}", claimId);
                else log.error("❌ Failed CLAIM_APPROVED | claimId={}", claimId, ex);
            });
    }

    public void publishClaimRejected(String claimId, String claimantEmail, String reason) {
        String payload = String.format(
            "{\"claimId\":\"%s\",\"claimantEmail\":\"%s\",\"reason\":\"%s\",\"eventType\":\"CLAIM_REJECTED\"}",
            claimId, claimantEmail, reason
        );
        kafkaTemplate.send(claimRejectedTopic, claimId, payload)
            .whenComplete((result, ex) -> {
                if (ex == null) log.info("✅ Published CLAIM_REJECTED | claimId={}", claimId);
                else log.error("❌ Failed CLAIM_REJECTED | claimId={}", claimId, ex);
            });
    }
}
