package com.laker.postman.http.runtime.error;

/**
 * Raised when a request must use a proxy but the selected proxy configuration is unusable.
 * The request fails instead of silently connecting directly.
 */
public class ProxyConfigurationException extends IllegalStateException {
    public ProxyConfigurationException(String message) {
        super(message);
    }
}
