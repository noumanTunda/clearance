package com.tundalabs.clearance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateClearanceRequestDto(
        @NotBlank @Size(max = 150) String applicantFullName,
        @NotBlank @Size(max = 200) String organizationUnit,
        @NotBlank @Size(max = 2000) String purpose) {
}
