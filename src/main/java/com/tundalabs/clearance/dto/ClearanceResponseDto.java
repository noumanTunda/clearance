package com.tundalabs.clearance.dto;

import com.tundalabs.clearance.domain.ClearanceStatus;
import java.time.Instant;

public record ClearanceResponseDto(
        Long id,
        String applicantUsername,
        String applicantFullName,
        String organizationUnit,
        String purpose,
        ClearanceStatus status,
        Instant createdAt,
        String reviewedBy,
        Instant reviewedAt,
        String approverRemarks,
        String approvedBy,
        Instant approvedAt,
        String verificationCode) {
}
