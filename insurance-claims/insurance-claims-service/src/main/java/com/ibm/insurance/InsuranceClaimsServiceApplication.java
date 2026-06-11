package com.ibm.insurance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.kafka.annotation.EnableKafka;

/**
 * Insurance Claims Service - Entry Point
 * Part of the IBM Full-Stack Insurance Claims Management System
 *
 * Responsibilities:
 * - Accept and validate insurance claim submissions via REST API
 * - Persist claim data to Oracle DB
 * - Trigger real-time fraud detection scoring
 * - Publish claim events to message queue for downstream processing
 * - Cache hot-path policy lookups via Redis
 *
 * @author Phani Varma Dantuluri
 */
@SpringBootApplication
@EnableCaching
@EnableKafka
public class InsuranceClaimsServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(InsuranceClaimsServiceApplication.class, args);
    }
}
