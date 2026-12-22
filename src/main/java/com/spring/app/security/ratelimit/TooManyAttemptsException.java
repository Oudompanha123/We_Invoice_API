package com.spring.app.security.ratelimit;

import com.spring.app.exception.BusinessException;
import lombok.Getter;
import org.springframework.http.HttpStatus;

/** 429 with a Retry-After header (see GlobalExceptionHandler). */
@Getter
public class TooManyAttemptsException extends BusinessException {

    private final long retryAfterSeconds;

    public TooManyAttemptsException(long retryAfterSeconds) {
        super(message(retryAfterSeconds), "TOO_MANY_ATTEMPTS", HttpStatus.TOO_MANY_REQUESTS);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    private static String message(long seconds) {
        long minutes = Math.max(1, (seconds + 59) / 60);
        return "Too many failed sign-in attempts. Try again in " + minutes + (minutes == 1 ? " minute." : " minutes.");
    }
}
