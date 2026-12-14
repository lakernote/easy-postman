package com.laker.postman.common.component;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.VisibleWhitespaceTokenPainter;
import org.fife.util.SwingUtils;

import javax.swing.text.TabExpander;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;

/**
 * Paints tokens whose resolved font differs from their syntax-style font.
 *
 * <p>Since RSyntaxTextArea 4.0 the default token painters draw with the style font
 * ({@code Style.font} or {@code host.getFont()}) instead of {@link RSyntaxTextArea#getFontForToken(Token)},
 * while token widths, caret placement and hit-testing still use
 * {@link RSyntaxTextArea#getFontMetricsForToken(Token)}. This painter mirrors the library's
 * {@code DefaultTokenPainter}/{@code VisibleWhitespaceTokenPainter#paintImpl} (modified BSD license)
 * but resolves the font and metrics per token, so fallback glyphs are drawn with exactly the
 * metrics used for layout. Background, tab line and whitespace marker painting reuse the
 * library's protected helpers.</p>
 */
final class FallbackFontTokenPainter extends VisibleWhitespaceTokenPainter {

    private final boolean whitespaceVisible;

    FallbackFontTokenPainter(boolean whitespaceVisible) {
        this.whitespaceVisible = whitespaceVisible;
    }

    boolean isWhitespaceVisible() {
        return whitespaceVisible;
    }

    @Override
    protected float paintImpl(Token token, Graphics2D g, float x, float y,
                              RSyntaxTextArea host, TabExpander e, float clipStart,
                              boolean selected, boolean useSTC) {
        float origX = x;
        int textOffs = token.getTextOffset();
        char[] text = token.getTextArray();
        int end = textOffs + token.length();
        int flushLen = 0;
        int flushIndex = textOffs;
        Color fg = useSTC ? host.getSelectedTextColor() : host.getForegroundForToken(token);
        Color bg = selected ? null : host.getBackgroundForToken(token);
        g.setFont(host.getFontForToken(token));
        FontMetrics fm = host.getFontMetricsForToken(token);
        int ascent = fm.getAscent();
        int height = fm.getHeight();

        for (int i = textOffs; i < end; i++) {
            char ch = text[i];
            if (ch == '\t') {
                float textEnd = x + SwingUtils.charsWidth(fm, text, flushIndex, flushLen);
                float nextTabStop = e.nextTabStop(textEnd, 0);
                if (bg != null) {
                    paintBackground(x, y, nextTabStop - x, height, g, ascent, host, bg);
                }
                g.setColor(fg);
                if (flushLen > 0) {
                    SwingUtils.drawChars(g, x, y, text, flushIndex, flushLen);
                    flushLen = 0;
                }
                if (whitespaceVisible) {
                    paintTabText(g, textEnd, y, nextTabStop, ascent, height);
                }
                flushIndex = i + 1;
                x = nextTabStop;
            } else if (ch == ' ' && whitespaceVisible) {
                // "flushLen + 1" keeps the space aligned the same way as the token width calculation
                float nextX = x + SwingUtils.charsWidth(fm, text, flushIndex, flushLen + 1);
                if (bg != null) {
                    paintBackground(x, y, nextX - x, height, g, ascent, host, bg);
                }
                g.setColor(fg);
                if (flushLen > 0) {
                    SwingUtils.drawChars(g, x, y, text, flushIndex, flushLen);
                    flushLen = 0;
                }
                paintSpaceText(g, nextX, y, ascent, SwingUtils.charWidth(fm, ' '), height);
                flushIndex = i + 1;
                x = nextX;
            } else {
                flushLen++;
            }
        }

        float nextX = x + SwingUtils.charsWidth(fm, text, flushIndex, flushLen);
        if (flushLen > 0 && nextX >= clipStart) {
            if (bg != null) {
                paintBackground(x, y, nextX - x, height, g, ascent, host, bg);
            }
            g.setColor(fg);
            SwingUtils.drawChars(g, x, y, text, flushIndex, flushLen);
        }

        if (host.getUnderlineForToken(token)) {
            g.setColor(fg);
            float underlineY = y + 1;
            SwingUtils.drawLine(g, origX, underlineY, nextX, underlineY);
        }

        if (host.getPaintTabLines() && origX == host.getMargin().left) {
            paintTabLines(token, origX, y, nextX, g, e, host);
        }
        return nextX;
    }
}
