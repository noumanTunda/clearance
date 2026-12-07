package com.tundalabs.clearance.service;

import com.tundalabs.clearance.dto.ApprovalDecisionDto;
import com.tundalabs.clearance.dto.ClearanceResponseDto;
import com.tundalabs.clearance.dto.CreateClearanceRequestDto;
import com.tundalabs.clearance.dto.VerificationResponseDto;

public interface ClearanceService {

    ClearanceResponseDto submit(CreateClearanceRequestDto request, String applicantUsername);

    ClearanceResponseDto review(
            Long requestId, ApprovalDecisionDto decision, String approverUsername);

    byte[] downloadCertificate(Long requestId, String username, boolean approver);

    VerificationResponseDto verify(String verificationCode);
}
