package com.tundalabs.clearance.controller;

import com.tundalabs.clearance.config.OpenApiConfig;
import com.tundalabs.clearance.dto.ApprovalDecisionDto;
import com.tundalabs.clearance.dto.ClearanceResponseDto;
import com.tundalabs.clearance.dto.CreateClearanceRequestDto;
import com.tundalabs.clearance.dto.VerificationResponseDto;
import com.tundalabs.clearance.service.ClearanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clearances")
@Tag(name = "Clearances", description = "Clearance submission, review, download, and verification.")
public class ClearanceController {

    private final ClearanceService clearanceService;

    public ClearanceController(ClearanceService clearanceService) {
        this.clearanceService = clearanceService;
    }

    @PostMapping
    @PreAuthorize("hasRole('APPLICANT')")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @Operation(summary = "Submit a new clearance request")
    public ResponseEntity<ClearanceResponseDto> submit(
            @Valid @RequestBody CreateClearanceRequestDto request,
            JwtAuthenticationToken authentication) {
        ClearanceResponseDto response =
                clearanceService.submit(request, username(authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PatchMapping("/{id}/review")
    @PreAuthorize("hasRole('APPROVER')")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @Operation(summary = "Approve or reject a pending clearance request")
    public ClearanceResponseDto review(
            @PathVariable Long id,
            @Valid @RequestBody ApprovalDecisionDto decision,
            JwtAuthenticationToken authentication) {
        return clearanceService.review(id, decision, username(authentication));
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("hasAnyRole('APPLICANT', 'APPROVER')")
    @SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
    @Operation(summary = "Download an approved certificate PDF")
    public ResponseEntity<byte[]> download(
            @PathVariable Long id, JwtAuthenticationToken authentication) {
        byte[] certificate =
                clearanceService.downloadCertificate(id, username(authentication), isApprover(authentication));
        String disposition = ContentDisposition.attachment()
                .filename("clearance-certificate-" + id + ".pdf")
                .build()
                .toString();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .body(certificate);
    }

    @GetMapping("/verify/{verificationCode}")
    @Operation(summary = "Verify a certificate UUID publicly")
    public VerificationResponseDto verify(@PathVariable String verificationCode) {
        return clearanceService.verify(verificationCode);
    }

    private String username(JwtAuthenticationToken authentication) {
        String username = authentication.getToken().getClaimAsString("preferred_username");
        if (username == null || username.isBlank()) {
            throw new AccessDeniedException("The bearer token has no preferred_username claim.");
        }
        return username;
    }

    private boolean isApprover(JwtAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_APPROVER"::equals);
    }
}
