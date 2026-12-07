package com.tundalabs.clearance.service;

import com.tundalabs.clearance.domain.ClearanceRequest;
import com.tundalabs.clearance.domain.ClearanceStatus;
import com.tundalabs.clearance.dto.ApprovalDecisionDto;
import com.tundalabs.clearance.dto.ClearanceResponseDto;
import com.tundalabs.clearance.dto.CreateClearanceRequestDto;
import com.tundalabs.clearance.dto.VerificationResponseDto;
import com.tundalabs.clearance.exception.BusinessRuleViolationException;
import com.tundalabs.clearance.exception.ComponentIntegrationException;
import com.tundalabs.clearance.exception.ResourceNotFoundException;
import com.tundalabs.clearance.integration.ObjectStorageAdapter;
import com.tundalabs.clearance.integration.PdfCertificateAdapter;
import com.tundalabs.clearance.repository.ClearanceRequestRepository;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClearanceServiceImpl implements ClearanceService {

    private static final Logger log = LoggerFactory.getLogger(ClearanceServiceImpl.class);

    private final ClearanceRequestRepository repository;
    private final PdfCertificateAdapter pdfCertificateAdapter;
    private final ObjectStorageAdapter objectStorageAdapter;

    public ClearanceServiceImpl(
            ClearanceRequestRepository repository,
            PdfCertificateAdapter pdfCertificateAdapter,
            ObjectStorageAdapter objectStorageAdapter) {
        this.repository = repository;
        this.pdfCertificateAdapter = pdfCertificateAdapter;
        this.objectStorageAdapter = objectStorageAdapter;
    }

    @Override
    @Transactional
    public ClearanceResponseDto submit(
            CreateClearanceRequestDto request, String applicantUsername) {
        ClearanceRequest entity = new ClearanceRequest();
        entity.setApplicantUsername(applicantUsername);
        entity.setApplicantFullName(request.applicantFullName().trim());
        entity.setOrganizationUnit(request.organizationUnit().trim());
        entity.setPurpose(request.purpose().trim());
        entity.setStatus(ClearanceStatus.PENDING);
        entity.setCreatedAt(Instant.now());
        return toResponse(repository.save(entity));
    }

    @Override
    @Transactional
    public ClearanceResponseDto review(
            Long requestId, ApprovalDecisionDto decision, String approverUsername) {
        ClearanceRequest request = repository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Clearance request " + requestId + " was not found."));

        if (request.getStatus() != ClearanceStatus.PENDING) {
            throw new BusinessRuleViolationException(
                    "Clearance request " + requestId + " has already been processed.");
        }

        if (decision.decision() == ApprovalDecisionDto.Decision.REJECTED) {
            return reject(request, decision.approverRemarks(), approverUsername);
        }
        return approve(request, approverUsername);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] downloadCertificate(Long requestId, String username, boolean approver) {
        ClearanceRequest request = repository.findById(requestId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Clearance request " + requestId + " was not found."));

        boolean owner = request.getApplicantUsername().equals(username);
        if (!approver && !owner) {
            throw new AccessDeniedException("You do not own this clearance request.");
        }
        if (request.getStatus() != ClearanceStatus.APPROVED
                || request.getCertificateObjectKey() == null) {
            throw new BusinessRuleViolationException(
                    "The certificate is available only for APPROVED requests.");
        }

        try (InputStream inputStream =
                objectStorageAdapter.download(request.getCertificateObjectKey())) {
            return inputStream.readAllBytes();
        } catch (IOException exception) {
            throw new ComponentIntegrationException(
                    ObjectStorageAdapter.COMPONENT_NAME,
                    "Unable to read the stored certificate.",
                    exception);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public VerificationResponseDto verify(String verificationCode) {
        ClearanceRequest request = repository
                .findByVerificationCodeAndStatus(verificationCode, ClearanceStatus.APPROVED)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "No valid certificate was found for the supplied verification code."));

        return new VerificationResponseDto(
                request.getVerificationCode(),
                "VALID",
                request.getApplicantFullName(),
                request.getOrganizationUnit(),
                request.getApprovedAt(),
                request.getApprovedBy());
    }

    private ClearanceResponseDto approve(ClearanceRequest request, String approverUsername) {
        Instant approvedAt = Instant.now();
        String verificationCode = UUID.randomUUID().toString();
        String objectKey = certificateObjectKey(request.getId(), approvedAt);

        request.setStatus(ClearanceStatus.APPROVED);
        request.setReviewedBy(approverUsername);
        request.setReviewedAt(approvedAt);
        request.setApprovedBy(approverUsername);
        request.setApprovedAt(approvedAt);
        request.setVerificationCode(verificationCode);
        request.setCertificateObjectKey(objectKey);

        byte[] certificate = pdfCertificateAdapter.generateCertificate(
                request.getApplicantFullName(),
                request.getApplicantUsername(),
                request.getOrganizationUnit(),
                request.getPurpose(),
                approvedAt,
                approverUsername,
                verificationCode);

        objectStorageAdapter.upload(objectKey, certificate);
        ClearanceRequest saved = repository.saveAndFlush(request);
        log.info("Approved clearance request {} with certificate {}", request.getId(), objectKey);
        return toResponse(saved);
    }

    private ClearanceResponseDto reject(
            ClearanceRequest request, String approverRemarks, String approverUsername) {
        if (approverRemarks == null || approverRemarks.isBlank()) {
            throw new BusinessRuleViolationException(
                    "Approver remarks are required when rejecting a request.");
        }
        Instant reviewedAt = Instant.now();
        request.setStatus(ClearanceStatus.REJECTED);
        request.setReviewedBy(approverUsername);
        request.setReviewedAt(reviewedAt);
        request.setApproverRemarks(approverRemarks.trim());
        ClearanceRequest saved = repository.saveAndFlush(request);
        log.info("Rejected clearance request {} by {}", request.getId(), approverUsername);
        return toResponse(saved);
    }

    private String certificateObjectKey(Long requestId, Instant approvedAt) {
        int year = approvedAt.atZone(ZoneOffset.UTC).getYear();
        return "certificates/" + year + "/" + requestId + ".pdf";
    }

    private ClearanceResponseDto toResponse(ClearanceRequest request) {
        return new ClearanceResponseDto(
                request.getId(),
                request.getApplicantUsername(),
                request.getApplicantFullName(),
                request.getOrganizationUnit(),
                request.getPurpose(),
                request.getStatus(),
                request.getCreatedAt(),
                request.getReviewedBy(),
                request.getReviewedAt(),
                request.getApproverRemarks(),
                request.getApprovedBy(),
                request.getApprovedAt(),
                request.getVerificationCode());
    }
}
