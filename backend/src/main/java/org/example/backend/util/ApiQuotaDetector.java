
package org.example.backend.util;

import org.example.backend.exception.ApiQuotaExceededException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.Locale;

public final class ApiQuotaDetector {

    private ApiQuotaDetector() {}

    public static boolean isQuotaExceeded(Throwable exception) {

        if (exception instanceof ApiQuotaExceededException) {
            return true;
        }

        if (exception instanceof WebClientResponseException ex) {

            int status = ex.getStatusCode().value();

            String body = ex.getResponseBodyAsString()
                    .toLowerCase(Locale.ROOT);

            if (status == 429) {
                return true;
            }

            if ((status == 403 || status == 400)
                    && containsQuotaMessage(body)) {
                return true;
            }

            return false;
        }

        String message = exception.getMessage();

        return message != null
                && containsQuotaMessage(
                message.toLowerCase(Locale.ROOT)
        );
    }

    private static boolean containsQuotaMessage(String message) {

        return message.contains("quota exceeded")
                || message.contains("resource_exhausted")
                || message.contains("rate limit")
                || message.contains("rate_limit")
                || message.contains("too many requests")
                || message.contains("requests per minute")
                || message.contains("requests per day")
                || message.contains("daily quota")
                || message.contains("per minute quota")
                || message.contains("limit exceeded")
                || message.contains("quota limit");
    }
}
