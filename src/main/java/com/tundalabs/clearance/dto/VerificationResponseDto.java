package com.tundalabs.clearance.dto;

import java.time.Instant;

public record VerificationResponseDto(
        String verificationCode,
        String status,
        String applicantFullName,
        String organizationUnit,
        Instant approvedAt,
        String approverUsername) {
}
