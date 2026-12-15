package com.laker.postman.model;

import lombok.Getter;
import lombok.Setter;

import java.util.Locale;

/**
 * Environment-scoped proxy override. A missing value or {@link #MODE_INHERIT} keeps the global proxy settings.
 * Text fields may contain {@code {{variable}}} placeholders resolved against the owning environment.
 */
@Getter
@Setter
public class EnvironmentProxySettings {
    public static final String MODE_INHERIT = "INHERIT";
    public static final String MODE_DISABLED = "DISABLED";
    public static final String MODE_MANUAL = "MANUAL";
    public static final String MODE_SYSTEM = "SYSTEM";
    public static final String TYPE_HTTP = "HTTP";
    public static final String TYPE_SOCKS = "SOCKS";

    private String mode = MODE_INHERIT;
    private String type = TYPE_HTTP;
    private String host = "";
    private String port = "";
    private String username = "";
    private String password = "";
    private boolean sslVerificationDisabled;

    public static String normalizeMode(String mode) {
        if (mode == null) {
            return MODE_INHERIT;
        }
        return switch (mode.trim().toUpperCase(Locale.ROOT)) {
            case MODE_DISABLED -> MODE_DISABLED;
            case MODE_MANUAL -> MODE_MANUAL;
            case MODE_SYSTEM -> MODE_SYSTEM;
            default -> MODE_INHERIT;
        };
    }

    public static String normalizeType(String type) {
        return type != null && TYPE_SOCKS.equalsIgnoreCase(type.trim()) ? TYPE_SOCKS : TYPE_HTTP;
    }

    public static String resolveMode(EnvironmentProxySettings settings) {
        return settings == null ? MODE_INHERIT : normalizeMode(settings.getMode());
    }

    public EnvironmentProxySettings copy() {
        EnvironmentProxySettings copy = new EnvironmentProxySettings();
        copy.setMode(mode);
        copy.setType(type);
        copy.setHost(host);
        copy.setPort(port);
        copy.setUsername(username);
        copy.setPassword(password);
        copy.setSslVerificationDisabled(sslVerificationDisabled);
        return copy;
    }
}
