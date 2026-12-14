package com.laker.postman.common.component;

import org.fife.ui.rsyntaxtextarea.DefaultTokenPainterFactory;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.Style;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenPainter;

import javax.swing.text.TabExpander;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Objects;

/**
 * Native RSyntaxTextArea token painting with token-aware selection measurement.
 *
 * <p>Tokens drawn with their syntax-style font stay in RSyntaxTextArea's default painter. Tokens that
 * {@link FallbackAwareRSyntaxTextArea} resolves to a fallback font are drawn by
 * {@link FallbackFontTokenPainter}, because RSyntaxTextArea 4.x native painters ignore
 * {@link RSyntaxTextArea#getFontForToken(Token)}. {@link #nextX(Token, int, float, RSyntaxTextArea, TabExpander)}
 * is adapted for the same reason: the library measures by token type while fonts are resolved per token.</p>
 */
public class StandardEditorTokenPainter implements TokenPainter {

    private TokenPainter nativePainter;
    private boolean nativePainterShowsWhitespace;
    private FallbackFontTokenPainter fallbackPainter;

    @Override
    public float nextX(Token token, int charCount, float x, RSyntaxTextArea host, TabExpander e) {
        if (token == null || charCount <= 0) {
            return x;
        }
        int measuredCharCount = Math.min(charCount, token.length());
        return x + token.getWidthUpTo(measuredCharCount, host, e, x);
    }

    @Override
    public float paint(Token token, Graphics2D graphics, float x, float y,
                       RSyntaxTextArea host, TabExpander e) {
        if (!isPaintable(token)) {
            return x;
        }
        applyTextAntialiasing(graphics, host);
        return painterFor(token, host).paint(token, graphics, x, y, host, e);
    }

    @Override
    public float paint(Token token, Graphics2D graphics, float x, float y,
                       RSyntaxTextArea host, TabExpander e, float clipStart) {
        if (!isPaintable(token)) {
            return x;
        }
        applyTextAntialiasing(graphics, host);
        return painterFor(token, host).paint(token, graphics, x, y, host, e, clipStart);
    }

    @Override
    public float paint(Token token, Graphics2D graphics, float x, float y,
                       RSyntaxTextArea host, TabExpander e, float clipStart, boolean paintBG) {
        if (!isPaintable(token)) {
            return x;
        }
        applyTextAntialiasing(graphics, host);
        return painterFor(token, host).paint(token, graphics, x, y, host, e, clipStart, paintBG);
    }

    @Override
    public float paintSelected(Token token, Graphics2D graphics, float x, float y,
                               RSyntaxTextArea host, TabExpander e, boolean useSTC) {
        if (!isPaintable(token)) {
            return x;
        }
        applyTextAntialiasing(graphics, host);
        return painterFor(token, host).paintSelected(token, graphics, x, y, host, e, useSTC);
    }

    @Override
    public float paintSelected(Token token, Graphics2D graphics, float x, float y,
                               RSyntaxTextArea host, TabExpander e, float clipStart, boolean useSTC) {
        if (!isPaintable(token)) {
            return x;
        }
        applyTextAntialiasing(graphics, host);
        return painterFor(token, host).paintSelected(token, graphics, x, y, host, e, clipStart, useSTC);
    }

    /**
     * RSyntaxTextArea only adds rendering hints when anti-aliasing is enabled; when disabled it leaves
     * {@code KEY_TEXT_ANTIALIASING} untouched, so text could still inherit smoothing from
     * {@code KEY_ANTIALIASING} set by ancestor painting. Force it off so the editor setting is authoritative.
     */
    protected static void applyTextAntialiasing(Graphics2D graphics, RSyntaxTextArea host) {
        if (graphics != null && !host.getAntiAliasingEnabled()) {
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        }
    }

    /**
     * Returns the painter for one token: RSyntaxTextArea's native painter when the token is drawn
     * with its syntax-style font, otherwise a painter that draws with the token's resolved font.
     */
    protected final TokenPainter painterFor(Token token, RSyntaxTextArea host) {
        if (!usesFallbackFont(token, host)) {
            return nativePainter(host);
        }
        boolean showWhitespace = host.isWhitespaceVisible();
        if (fallbackPainter == null || fallbackPainter.isWhitespaceVisible() != showWhitespace) {
            fallbackPainter = new FallbackFontTokenPainter(showWhitespace);
        }
        return fallbackPainter;
    }

    /**
     * Returns RSyntaxTextArea's native painter. Kept with its original signature for binary compatibility
     * with already-compiled subclasses (e.g. released plugins); new code should prefer
     * {@link #painterFor(Token, RSyntaxTextArea)}, which also handles tokens drawn with a fallback font.
     */
    protected final TokenPainter nativePainter(RSyntaxTextArea host) {
        boolean showWhitespace = host.isWhitespaceVisible();
        if (nativePainter == null || nativePainterShowsWhitespace != showWhitespace) {
            nativePainter = new DefaultTokenPainterFactory().getTokenPainter(host);
            nativePainterShowsWhitespace = showWhitespace;
        }
        return nativePainter;
    }

    /** RSyntaxTextArea 4.x native painters always draw with the style font rather than getFontForToken. */
    private static boolean usesFallbackFont(Token token, RSyntaxTextArea host) {
        Style style = host.getSyntaxScheme().getStyle(token.getType());
        Font styleFont = style != null && style.font != null ? style.font : host.getFont();
        return !Objects.equals(host.getFontForToken(token), styleFont);
    }

    private boolean isPaintable(Token token) {
        return token != null && token.isPaintable();
    }
}
