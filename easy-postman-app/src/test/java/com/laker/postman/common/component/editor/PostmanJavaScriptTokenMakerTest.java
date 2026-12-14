package com.laker.postman.common.component.editor;

import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.testng.annotations.Test;

import javax.swing.text.Segment;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;

/**
 * Guards the addToken override against RSyntaxTextArea regenerating JavaScriptTokenMaker (JFlex 1.9.1 in 4.1).
 */
public class PostmanJavaScriptTokenMakerTest {

    @Test
    public void shouldHighlightPostmanIdentifiers() {
        Map<String, Integer> types = tokenTypes("pm.test('ok', () => pm.response.to.have.status(200));");

        assertEquals(types.get("pm"), Integer.valueOf(TokenTypes.RESERVED_WORD));
        assertEquals(types.get("test"), Integer.valueOf(TokenTypes.FUNCTION));
        assertEquals(types.get("response"), Integer.valueOf(TokenTypes.ANNOTATION));
        assertEquals(types.get("to"), Integer.valueOf(TokenTypes.RESERVED_WORD_2));
        assertEquals(types.get("status"), Integer.valueOf(TokenTypes.VARIABLE));
    }

    @Test
    public void shouldKeepOrdinaryIdentifiersUnchanged() {
        Map<String, Integer> types = tokenTypes("const myValue = 1;");

        assertEquals(types.get("myValue"), Integer.valueOf(TokenTypes.IDENTIFIER));
        assertEquals(types.get("const"), Integer.valueOf(TokenTypes.RESERVED_WORD));
    }

    private static Map<String, Integer> tokenTypes(String line) {
        char[] chars = line.toCharArray();
        Segment segment = new Segment(chars, 0, chars.length);
        Map<String, Integer> types = new HashMap<>();
        for (Token t = new PostmanJavaScriptTokenMaker().getTokenList(segment, TokenTypes.NULL, 0);
             t != null && t.isPaintable(); t = t.getNextToken()) {
            types.putIfAbsent(t.getLexeme(), t.getType());
        }
        return types;
    }
}
