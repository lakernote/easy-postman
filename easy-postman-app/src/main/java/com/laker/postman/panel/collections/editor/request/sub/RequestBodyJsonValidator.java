package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.util.JsonUtil;
import com.laker.postman.util.MessageKeys;
import tools.jackson.core.JacksonException;
import tools.jackson.core.TokenStreamLocation;
import tools.jackson.core.exc.StreamConstraintsException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RequestBodyJsonValidator {
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{[^{}\"\\r\\n\\x{85}\\x{2028}\\x{2029}]++}}");
    private static final int UNLOCATED = -1;

    private RequestBodyJsonValidator() {
    }

    /** An unlocated diagnostic describes a validation limit, without marking a source character. */
    record Diagnostic(String messageKey, int offset, int highlightOffset, String detail) {
        private static Diagnostic at(String source, String messageKey, int position, String detail) {
            int highlight = Math.min(position, source.length() - 1);
            while (highlight > 0 && (source.charAt(highlight) == '\n' || source.charAt(highlight) == '\r')) {
                highlight--;
            }
            return new Diagnostic(messageKey, position, highlight, detail);
        }
    }

    static Diagnostic validate(String source) {
        MaskedBody body = source.contains("{{") ? maskVariables(source) : new MaskedBody(source, UNLOCATED);
        try {
            JsonUtil.validateJson(body.text());
        } catch (StreamConstraintsException error) {
            return new Diagnostic(MessageKeys.REQUEST_BODY_JSON_VALIDATION_LIMIT, UNLOCATED, UNLOCATED,
                    error.getOriginalMessage());
        } catch (JacksonException error) {
            TokenStreamLocation location = error.getLocation();
            long charOffset = location == null ? 0 : location.getCharOffset();
            int position = (int) Math.max(0, Math.min(charOffset, source.length()));
            if (body.invalidNumberOffset() < 0 || position < body.invalidNumberOffset()) {
                String detail = error.getOriginalMessage();
                String key = detail.contains("was expecting comma to separate")
                        ? MessageKeys.REQUEST_BODY_JSON_MISSING_COMMA
                        : MessageKeys.REQUEST_BODY_JSON_INVALID;
                return Diagnostic.at(source, key, position, detail);
            }
        }
        return body.invalidNumberOffset() < 0 ? null
                : Diagnostic.at(source, MessageKeys.REQUEST_BODY_JSON_INVALID_NUMBER, body.invalidNumberOffset(), null);
    }

    private static MaskedBody maskVariables(String source) {
        Matcher variable = VARIABLE.matcher(source);
        StringBuilder masked = null;
        int invalidNumberOffset = UNLOCATED;
        int offset = 0;
        while (offset < source.length()) {
            char character = source.charAt(offset);
            if (character == '"') {
                offset = endOfString(source, offset + 1);
            } else if (source.startsWith("//", offset)) {
                offset += 2;
                while (offset < source.length() && source.charAt(offset) != '\r' && source.charAt(offset) != '\n') {
                    offset++;
                }
            } else if (source.startsWith("/*", offset)) {
                int end = source.indexOf("*/", offset + 2);
                offset = end < 0 ? source.length() : end + 2;
            } else if (variableAt(source, offset, variable)) {
                int start = offset;
                while (start > 0 && isNumberCharacter(source.charAt(start - 1))
                        && !isLiteralSuffix(source, start - 1)) {
                    start--;
                }
                int end = variable.end();
                boolean numeric = start < offset;
                while (end < source.length()) {
                    if (isNumberCharacter(source.charAt(end))) {
                        numeric = true;
                        end++;
                    } else if (variableAt(source, end, variable)) {
                        end = variable.end();
                    } else {
                        break;
                    }
                }

                if (numeric && invalidNumberOffset < 0) {
                    invalidNumberOffset = invalidNumberPunctuation(source, start, end, variable);
                }
                if (masked == null) {
                    masked = new StringBuilder(source);
                }
                // Preserve offsets for both the next concrete error and the editor's underline.
                masked.setCharAt(start, numeric ? '1' : '"');
                for (int index = start + 1; index < end; index++) {
                    masked.setCharAt(index, ' ');
                }
                if (!numeric) {
                    masked.setCharAt(end - 1, '"');
                }
                offset = end;
            } else {
                offset++;
            }
        }
        return new MaskedBody(masked == null ? source : masked.toString(), invalidNumberOffset);
    }

    private static int endOfString(String source, int offset) {
        while (offset < source.length()) {
            char character = source.charAt(offset++);
            if (character == '"') {
                break;
            }
            if (character == '\\' && offset < source.length()) {
                offset++;
            }
        }
        return offset;
    }

    private static boolean variableAt(String source, int offset, Matcher variable) {
        return source.startsWith("{{", offset) && variable.region(offset, source.length()).lookingAt();
    }

    private static boolean isNumberCharacter(char character) {
        return (character >= '0' && character <= '9') || ".+-eE".indexOf(character) >= 0;
    }

    /** An exponent marker belongs to a number only after a digit or decimal point, unlike the "e" in true/false. */
    private static boolean isLiteralSuffix(String source, int offset) {
        char character = source.charAt(offset);
        if (character != 'e' && character != 'E') {
            return false;
        }
        if (offset == 0) {
            return true;
        }
        char previous = source.charAt(offset - 1);
        return !(previous >= '0' && previous <= '9') && previous != '.' && previous != '}';
    }

    private static int invalidNumberPunctuation(String source, int start, int end, Matcher variable) {
        boolean decimalPoint = false;
        boolean exponent = false;
        for (int offset = start; offset < end;) {
            if (variableAt(source, offset, variable)) {
                offset = variable.end();
                continue;
            }
            // Check punctuation that cannot become valid through any substitution.
            char character = source.charAt(offset);
            if (character == '.') {
                if (decimalPoint || exponent) {
                    return offset;
                }
                decimalPoint = true;
            } else if (character == 'e' || character == 'E') {
                if (exponent) {
                    return offset;
                }
                exponent = true;
            } else if ((character == '+' || character == '-') && !(offset == start && character == '-')) {
                if (offset == start || "eE}".indexOf(source.charAt(offset - 1)) < 0) {
                    return offset;
                }
            }
            offset++;
        }
        return UNLOCATED;
    }

    private record MaskedBody(String text, int invalidNumberOffset) {
    }

}
