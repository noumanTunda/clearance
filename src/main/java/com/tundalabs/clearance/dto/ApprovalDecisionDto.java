package com.tundalabs.clearance.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ApprovalDecisionDto(
        @NotNull Decision decision,
        @Size(max = 2000) String approverRemarks) {

    public enum Decision {
        APPROVED,
        REJECTED
    }

    @JsonIgnore
    @AssertTrue(message = "approverRemarks is required when decision is REJECTED")
    public boolean isRemarksValid() {
        return decision != Decision.REJECTED
                || (approverRemarks != null && !approverRemarks.isBlank());
    }
}
