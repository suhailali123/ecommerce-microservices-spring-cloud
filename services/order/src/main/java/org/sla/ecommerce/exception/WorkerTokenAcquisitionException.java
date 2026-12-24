package org.sla.ecommerce.exception;

public class WorkerTokenAcquisitionException extends RuntimeException {

    public WorkerTokenAcquisitionException() {
        super("Could not obtain an OAuth2 client token for product release");
    }

    public WorkerTokenAcquisitionException(Throwable cause) {
        super("Could not obtain an OAuth2 client token for product release", cause);
    }
}
