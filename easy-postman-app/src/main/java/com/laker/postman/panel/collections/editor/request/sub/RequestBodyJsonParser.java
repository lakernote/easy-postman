package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.common.constants.ModernColors;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import lombok.extern.slf4j.Slf4j;
import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.parser.AbstractParser;
import org.fife.ui.rsyntaxtextarea.parser.DefaultParseResult;
import org.fife.ui.rsyntaxtextarea.parser.DefaultParserNotice;
import org.fife.ui.rsyntaxtextarea.parser.ParseResult;
import org.fife.ui.rsyntaxtextarea.parser.ParserNotice;

import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import java.util.concurrent.ExecutionException;

/** Bridges the editor's debounced parsing to background validation of a text snapshot. */
@Slf4j
final class RequestBodyJsonParser extends AbstractParser {
    /** Larger bodies are not copied off the document for live validation. */
    static final int DEFAULT_MAX_VALIDATED_LENGTH = 5 * 1024 * 1024;

    private final RSyntaxTextArea editor;
    private final int maxValidatedLength;
    // All scheduling and result publication happen on the EDT.
    private long revision;
    private long requestedRevision = -1;
    private long validatedRevision = -1;
    private boolean running;
    private RequestBodyJsonValidator.Diagnostic diagnostic;

    RequestBodyJsonParser(RSyntaxTextArea editor) {
        this(editor, DEFAULT_MAX_VALIDATED_LENGTH);
    }

    RequestBodyJsonParser(RSyntaxTextArea editor, int maxValidatedLength) {
        this.editor = editor;
        this.maxValidatedLength = maxValidatedLength;
        setEnabled(false);
        editor.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                contentChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                contentChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                // RSyntaxTextArea also uses these events for style changes.
            }
        });
    }

    private void contentChanged() {
        // Located errors clear immediately; unlocated warnings stay until the next parse replaces them.
        if (validatedRevision == revision && diagnostic != null && diagnostic.offset() >= 0) {
            diagnostic = null;
            // Publish the empty cached result before invalidating it. The editor still debounces the next parse.
            editor.forceReparsing(this);
        }
        revision++;
    }

    void setActive(boolean active) {
        if (active != isEnabled()) {
            revision++;
            setEnabled(active);
            editor.forceReparsing(this);
        }
    }

    @Override
    public ParseResult parse(RSyntaxDocument document, String style) {
        Element lines = document.getDefaultRootElement();
        DefaultParseResult result = new DefaultParseResult(this);
        result.setParsedLines(0, lines.getElementCount() - 1);
        if (validatedRevision == revision) {
            if (diagnostic != null) {
                result.addNotice(toNotice(lines, diagnostic));
            }
            return result;
        }

        requestedRevision = revision;
        if (document.getLength() > maxValidatedLength) {
            validatedRevision = revision;
            diagnostic = new RequestBodyJsonValidator.Diagnostic(MessageKeys.REQUEST_BODY_JSON_VALIDATION_LIMIT,
                    -1, -1, "Body exceeds " + maxValidatedLength + " characters");
            result.addNotice(toNotice(lines, diagnostic));
            return result;
        }
        if (!running) {
            try {
                validateInBackground(document.getText(0, document.getLength()), revision);
            } catch (BadLocationException error) {
                result.setError(error);
            }
        }
        return result;
    }

    private void validateInBackground(String text, long snapshotRevision) {
        running = true;
        new SwingWorker<RequestBodyJsonValidator.Diagnostic, Void>() {
            @Override
            protected RequestBodyJsonValidator.Diagnostic doInBackground() {
                return RequestBodyJsonValidator.validate(text);
            }

            @Override
            protected void done() {
                running = false;
                if (snapshotRevision == revision) {
                    validatedRevision = snapshotRevision;
                    diagnostic = null;
                    try {
                        diagnostic = get();
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                    } catch (ExecutionException error) {
                        log.warn("Request body JSON validation failed", error.getCause());
                    }
                }
                // Retry only if the editor has already requested the newer revision.
                if (isEnabled() && requestedRevision == revision) {
                    editor.forceReparsing(RequestBodyJsonParser.this);
                }
            }
        }.execute();
    }

    private DefaultParserNotice toNotice(Element lines, RequestBodyJsonValidator.Diagnostic issue) {
        if (issue.offset() < 0) {
            DefaultParserNotice notice = new DefaultParserNotice(this, I18nUtil.getMessage(issue.messageKey()), 0);
            notice.setShowInEditor(false);
            notice.setLevel(ParserNotice.Level.WARNING);
            notice.setColor(ModernColors.getWarning());
            notice.setToolTipText(issue.detail());
            return notice;
        }

        int position = issue.offset();
        int line = lines.getElementIndex(position);
        int column = position - lines.getElement(line).getStartOffset();
        String message = I18nUtil.getMessage(issue.messageKey(),
                Integer.toString(line + 1), Integer.toString(column + 1));

        int offset = issue.highlightOffset();
        DefaultParserNotice notice = new DefaultParserNotice(this, message, lines.getElementIndex(offset), offset, 1);
        notice.setColor(ModernColors.getError());
        notice.setToolTipText(issue.detail() == null ? message : issue.detail());
        return notice;
    }
}
