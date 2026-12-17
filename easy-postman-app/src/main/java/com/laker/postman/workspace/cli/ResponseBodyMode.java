package com.laker.postman.workspace.cli;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Locale;

/**
 * Controls which HTTP exchange details a workspace run prints to the terminal.
 */
@Getter
@RequiredArgsConstructor
public enum ResponseBodyMode {
    FAILED(1024),
    ALL(4096),
    NONE(0);

    public static final String OPTION = "--response-body";

    private final int maxPreviewChars;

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
}
