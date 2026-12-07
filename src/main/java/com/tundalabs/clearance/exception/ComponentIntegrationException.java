package com.tundalabs.clearance.exception;

public class ComponentIntegrationException extends RuntimeException {

    private final String failedComponent;

    public ComponentIntegrationException(String failedComponent, String message) {
        super(message);
        this.failedComponent = failedComponent;
    }

    public ComponentIntegrationException(
            String failedComponent, String message, Throwable cause) {
        super(message, cause);
        this.failedComponent = failedComponent;
    }

    public String getFailedComponent() {
        return failedComponent;
    }
}
