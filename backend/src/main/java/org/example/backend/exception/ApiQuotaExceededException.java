
package org.example.backend.exception;

public class ApiQuotaExceededException extends RuntimeException {

    public ApiQuotaExceededException(String message) {
        super(message);
    }

    public ApiQuotaExceededException(String message, Throwable cause) {
        super(message, cause);
    }
}
