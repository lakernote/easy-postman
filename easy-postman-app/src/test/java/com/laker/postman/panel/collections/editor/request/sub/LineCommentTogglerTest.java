package com.laker.postman.panel.collections.editor.request.sub;

import com.laker.postman.panel.collections.editor.request.sub.LineCommentToggler.CommentStyle;
import com.laker.postman.panel.collections.editor.request.sub.LineCommentToggler.Result;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.testng.annotations.Test;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;

public class LineCommentTogglerTest {

    private static String apply(String text, Result result) {
        return text.substring(0, result.replaceStart()) + result.replacement() + text.substring(result.replaceEnd());
    }

    @Test
    public void shouldCommentSelectedJsonLinesAtCommonIndent() {
        String text = "{\n    \"point\": {\n      \"lat\": 1\n    },\n  \"x\": 2\n}";
        int start = text.indexOf("    \"point\"");
        int end = text.indexOf("    },") + "    },".length();

        Result result = LineCommentToggler.toggle(text, start, end, CommentStyle.JSON);

        assertEquals(apply(text, result),
                "{\n    // \"point\": {\n    //   \"lat\": 1\n    // },\n  \"x\": 2\n}");
        assertEquals(result.selectionStart(), start);
        assertEquals(result.selectionEnd(), start + result.replacement().length());
    }

    @Test
    public void shouldUncommentWhenAllSelectedLinesAreCommented() {
        String text = "{\n    // \"a\": 1,\n\n    //\"b\": 2\n}";
        int start = text.indexOf("    //");
        int end = text.lastIndexOf("2") + 1;

        Result result = LineCommentToggler.toggle(text, start, end, CommentStyle.JSON);

        assertEquals(apply(text, result), "{\n    \"a\": 1,\n\n    \"b\": 2\n}");
    }

    @Test
    public void shouldCommentAllWhenSelectionIsMixed() {
        String text = "// a\nb";

        Result result = LineCommentToggler.toggle(text, 0, text.length(), CommentStyle.JSON);

        assertEquals(apply(text, result), "// // a\n// b");
    }

    @Test
    public void shouldIgnoreLineWhenSelectionEndsAtItsStart() {
        String text = "a\nb\nc";

        Result result = LineCommentToggler.toggle(text, 0, 2, CommentStyle.JSON);

        assertEquals(apply(text, result), "// a\nb\nc");
    }

    @Test
    public void shouldToggleCaretLineAndKeepCaretOnSameCharacter() {
        String text = "x\n  \"city\": 1\ny";
        int caret = text.indexOf("city");

        Result commented = LineCommentToggler.toggle(text, caret, caret, CommentStyle.JSON);
        String afterComment = apply(text, commented);

        assertEquals(afterComment, "x\n  // \"city\": 1\ny");
        assertEquals(commented.selectionStart(), afterComment.indexOf("city"));

        Result uncommented = LineCommentToggler.toggle(afterComment, commented.selectionStart(),
                commented.selectionStart(), CommentStyle.JSON);
        String restored = apply(afterComment, uncommented);

        assertEquals(restored, text);
        assertEquals(uncommented.selectionStart(), caret);
    }

    @Test
    public void shouldToggleXmlLinesWithBlockMarkers() {
        String text = "<root>\n  <a>1</a>\n  <b>2</b>\n</root>";
        int start = text.indexOf("  <a>");
        int end = text.indexOf("</b>") + 4;

        Result commented = LineCommentToggler.toggle(text, start, end, CommentStyle.XML);
        String afterComment = apply(text, commented);
        assertEquals(afterComment, "<root>\n  <!-- <a>1</a> -->\n  <!-- <b>2</b> -->\n</root>");

        Result uncommented = LineCommentToggler.toggle(afterComment, commented.selectionStart(),
                commented.selectionEnd(), CommentStyle.XML);
        assertEquals(apply(afterComment, uncommented), text);
    }

    @Test
    public void shouldResolveStyleFromSyntax() {
        assertEquals(CommentStyle.forSyntax(SyntaxConstants.SYNTAX_STYLE_JSON_WITH_COMMENTS), CommentStyle.JSON);
        assertEquals(CommentStyle.forSyntax(SyntaxConstants.SYNTAX_STYLE_XML), CommentStyle.XML);
        assertNull(CommentStyle.forSyntax(SyntaxConstants.SYNTAX_STYLE_NONE));
    }
}
