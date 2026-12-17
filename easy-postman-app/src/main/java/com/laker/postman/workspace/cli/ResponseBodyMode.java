package com.laker.postman.workspace.cli;

import java.util.Locale;

/**
 * Controls which HTTP exchange details a workspace run prints to the terminal.
 */
public enum ResponseBodyMode {
    FAILED,
    ALL,
    NONE;

    public static final String OPTION = "--response-body";
    public static final String LIMIT_OPTION = "--response-body-limit";
    public static final int DEFAULT_PREVIEW_CHARS = 64 * 1024;
    public static final int UNLIMITED_PREVIEW_CHARS = 0;

    /**
     * @param failed the request failed a script/test, errored, or returned HTTP status 400 or above
     */
    public boolean shouldPrint(boolean failed) {
        return this == ALL || this == FAILED && failed;
    }

    public static ResponseBodyMode parse(String value) {
        if (value != null) {
            for (ResponseBodyMode mode : values()) {
                if (mode.name().equals(value.trim().toUpperCase(Locale.ROOT))) {
                    return mode;
                }
            }
        }
        throw new IllegalArgumentException(OPTION + " must be one of: failed, all, none");
    }

    /**
     * @return the per-section preview limit; {@link #UNLIMITED_PREVIEW_CHARS} disables truncation
     */
    public static int parseLimit(String value) {
        try {
            int parsed = Integer.parseInt(value == null ? "" : value.trim());
            if (parsed >= 0) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
            // Reported below with the option name.
        }
        throw new IllegalArgumentException(LIMIT_OPTION + " must be a non-negative number (0 disables truncation)");
    }
}
