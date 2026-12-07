package com.tundalabs.clearance.dto;

import java.time.Instant;

public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String errorCode,
        String failedComponent,
        String message,
        String path) {
}
