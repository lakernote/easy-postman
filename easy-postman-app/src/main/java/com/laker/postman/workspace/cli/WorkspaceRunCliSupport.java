package com.laker.postman.workspace.cli;

import com.laker.postman.http.runtime.file.ResponseFiles;
import com.laker.postman.http.runtime.model.HttpResponse;
import com.laker.postman.http.runtime.model.PreparedRequest;
import com.laker.postman.request.model.RequestBodyTypes;
import com.laker.postman.util.JsonUtil;
import lombok.experimental.UtilityClass;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@UtilityClass
public class WorkspaceRunCliSupport {
    private static final Pattern TERMINAL_CONTROL_CHARS = Pattern.compile("[\\p{Cc}&&[^\\n\\t]]");

    public WorkspaceRunObserver responseBodyObserver(PrintStream out, ResponseBodyMode mode) {
        if (out == null || mode == null || mode == ResponseBodyMode.NONE) {
            return WorkspaceRunObserver.NO_OP;
        }
        return (iteration, request, execution, report) -> {
            HttpResponse response = execution.getResponse();
            boolean failed = !report.passed() || response != null && response.code >= 400;
            if (!mode.shouldPrint(failed)) {
                return;
            }
            int maxChars = mode.getMaxPreviewChars();
            if (failed) {
                printRequestPreview(out, execution.getRequest(), maxChars);
            }
            if (response != null) {
                if (failed) {
                    printResponseHeaders(out, response, maxChars);
                }
                printResponseBody(out, response, maxChars, failed);
            } else if (failed) {
                out.println("    Response: [no response available]");
            }
        };
    }

    private void printRequestPreview(PrintStream out, PreparedRequest request, int maxChars) {
        if (request == null || request.sentHeadersList == null) {
            out.println("    Request: [no outbound snapshot]");
            return;
        }
        printPreview(out, "Request", request.sentMethod + " " + request.sentUrl, maxChars, false);
        printHeaderPreview(out, "Request headers", request.sentHeadersList.stream()
                .map(header -> header.getKey() + ": " + header.getValue()), maxChars);

        String body = request.sentRequestBody;
        if (body != null && RequestBodyTypes.BODY_TYPE_BINARY.equals(request.bodyType)) {
            body = "[binary upload; text preview unavailable]";
        } else if (body != null && request.isMultipart) {
            body = "[multipart form data; text preview unavailable]";
        }
        printPreview(out, "Request body", body, maxChars, false);
    }

    private void printResponseHeaders(PrintStream out, HttpResponse response, int maxChars) {
        if (response.headers == null) {
            out.println("    Response headers: [unavailable]");
            return;
        }
        printHeaderPreview(out, "Response headers", response.headers.entrySet().stream()
                .flatMap(header -> header.getValue().stream().map(value -> header.getKey() + ": " + value)), maxChars);
    }

    private void printHeaderPreview(PrintStream out, String label, Stream<String> headers, int maxChars) {
        // Keep enough lookahead to detect truncation and a surrogate pair across the boundary.
        int captureLimit = maxChars + 2;
        StringBuilder text = new StringBuilder();
        Iterator<String> lines = headers.iterator();
        while (lines.hasNext() && text.length() < captureLimit) {
            if (!text.isEmpty()) {
                text.append('\n');
            }
            String line = lines.next();
            text.append(line, 0, Math.min(line.length(), captureLimit - text.length()));
        }
        printPreview(out, label, text.toString(), maxChars, lines.hasNext());
    }

    private void printResponseBody(PrintStream out, HttpResponse response, int maxChars, boolean showEmpty) {
        if (ResponseFiles.isFileResponse(response) || response.filePath != null
                || response.bodyOmitted || response.bodyIncomplete) {
            out.println("    Response body: [text preview unavailable]");
            return;
        }
        if (showEmpty || response.body != null && !response.body.isEmpty()) {
            printPreview(out, "Response body", response.body, maxChars, response.bodyPreviewTruncated);
        }
    }

    private void printPreview(PrintStream out, String label, String text, int maxChars, boolean truncated) {
        if (text == null || text.isEmpty()) {
            out.printf("    %s: [empty]%n", label);
            return;
        }

        int end = Math.min(text.length(), maxChars);
        if (end < text.length() && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) {
            end--;
        }
        String preview = TERMINAL_CONTROL_CHARS.matcher(text.substring(0, end).replace("\r\n", "\n"))
                .replaceAll("\uFFFD");
        out.printf("    %s: %s%n", label, preview.replace("\n", "\n      "));
        if (end < text.length() || truncated) {
            out.printf("    [%s truncated]%n", label);
        }
    }

    public void saveReport(Path path, WorkspaceRunReport report) throws Exception {
        Path normalized = path.toAbsolutePath().normalize();
        Path parent = normalized.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(normalized, JsonUtil.toJsonPrettyStr(report), StandardCharsets.UTF_8);
    }

    public void printCompletion(PrintStream out, String commandName, WorkspaceRunReport report) {
        out.printf(
                "%s completed: status=%s iterations=%d total=%d passed=%d failed=%d tests=%d/%d elapsedMs=%d%n",
                commandName,
                report.status(),
                report.iterations(),
                report.totalRequests(),
                report.passedRequests(),
                report.failedRequests(),
                report.passedTests(),
                report.totalTests(),
                report.elapsedTimeMs()
        );
    }

    public String describe(Throwable failure) {
        String message = failure == null ? null : failure.getMessage();
        return message == null || message.isBlank()
                ? failure == null ? "unknown error" : failure.getClass().getSimpleName()
                : message;
    }
}
