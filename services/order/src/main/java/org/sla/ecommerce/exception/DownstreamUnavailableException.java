package org.sla.ecommerce.exception;

public class DownstreamUnavailableException extends RuntimeException {

    private final String service;

    public DownstreamUnavailableException(String service, Throwable cause) {
        super(service + " is temporarily unavailable. Please try again later.", cause);
        this.service = service;
    }

    public String getService() {
        return service;
    }
}