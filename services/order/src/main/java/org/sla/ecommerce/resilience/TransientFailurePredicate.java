package org.sla.ecommerce.resilience;

import java.io.IOException;
import java.util.function.Predicate;

import org.sla.ecommerce.exception.BusinessException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import feign.FeignException;
import feign.RetryableException;

public class TransientFailurePredicate implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable throwable) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (t instanceof BusinessException) {
                return false;
            }
            if (t instanceof RetryableException
                    || t instanceof IOException
                    || t instanceof ResourceAccessException
                    || t instanceof HttpServerErrorException) {
                return true;
            }
            if (t instanceof FeignException feignException && feignException.status() >= 500) {
                return true;
            }
        }
        return false;
    }
}