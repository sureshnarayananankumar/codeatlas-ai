package com.codeatlas.gateway.provider;

/** Provider call failure. {@code retryable} is true for rate limits, 5xx and network errors. */
public class ProviderException extends RuntimeException {

    private static final long serialVersionUID = 1L;
    private final int status;
    private final boolean retryable;

    public ProviderException(String message, int status, boolean retryable) {
        super(message);
        this.status = status;
        this.retryable = retryable;
    }

    public int status() {
        return status;
    }

    public boolean retryable() {
        return retryable;
    }

    public static ProviderException fromStatus(String provider, int status, String body) {
        boolean retry = status == 408 || status == 409 || status == 429 || status >= 500;
        String snippet = body == null ? "" : body.replaceAll("\\s+", " ");
        if (snippet.length() > 200) snippet = snippet.substring(0, 200);
        return new ProviderException(provider + " returned HTTP " + status + ": " + snippet, status, retry);
    }
}
