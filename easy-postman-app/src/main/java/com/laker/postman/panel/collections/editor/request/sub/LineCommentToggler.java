package com.laker.postman.panel.collections.editor.request.sub;

import lombok.experimental.UtilityClass;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * IntelliJ 风格的行注释切换：选中行全部已注释时取消注释，否则统一注释。
 * <p>
 * 纯文本计算，不依赖 Swing 组件，便于单元测试；调用方负责把结果写回编辑器。
 */
@UtilityClass
class LineCommentToggler {

    enum CommentStyle {
        JSON("//", ""),
        XML("<!--", "-->");

        private final String prefix;
        private final String suffix;

        CommentStyle(String prefix, String suffix) {
            this.prefix = prefix;
            this.suffix = suffix;
        }

        static CommentStyle forSyntax(String syntaxStyle) {
            if (SyntaxConstants.SYNTAX_STYLE_JSON_WITH_COMMENTS.equals(syntaxStyle)) {
                return JSON;
            }
            if (SyntaxConstants.SYNTAX_STYLE_XML.equals(syntaxStyle)) {
                return XML;
            }
            return null;
        }

        private boolean hasSuffix() {
            return !suffix.isEmpty();
        }
    }

    /**
     * @param replaceStart 被替换区间起点（首行行首）
     * @param replaceEnd   被替换区间终点（末行行尾，不含换行符）
     * @param replacement  替换文本
     * @param selectionStart 新的选区起点
     * @param selectionEnd   新的选区终点；与起点相等时表示仅放置光标
     */
    record Result(int replaceStart, int replaceEnd, String replacement, int selectionStart, int selectionEnd) {
    }

    static Result toggle(String text, int selectionStart, int selectionEnd, CommentStyle style) {
        int selStart = clamp(Math.min(selectionStart, selectionEnd), text.length());
        int selEnd = clamp(Math.max(selectionStart, selectionEnd), text.length());
        boolean hasSelection = selEnd > selStart;
        // 与 IDEA 一致：选区结束在某行行首时，该行不参与切换
        int effectiveEnd = hasSelection && selEnd > 0 && text.charAt(selEnd - 1) == '\n' ? selEnd - 1 : selEnd;

        int blockStart = text.lastIndexOf('\n', selStart - 1) + 1;
        int blockEnd = text.indexOf('\n', effectiveEnd);
        if (blockEnd < 0) {
            blockEnd = text.length();
        }

        String[] lines = text.substring(blockStart, blockEnd).split("\n", -1);
        List<Integer> targets = targetLines(lines);
        boolean uncomment = targets.stream().allMatch(i -> isCommented(lines[i], style));
        Set<Integer> targetSet = new HashSet<>(targets);

        int[] insertedAt = new int[lines.length];
        int[] delta = new int[lines.length];
        int minIndent = uncomment ? 0 : minIndent(lines, targets);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String updated = line;
            if (targetSet.contains(i)) {
                updated = uncomment ? uncommentLine(line, style) : commentLine(line, minIndent, style);
                insertedAt[i] = uncomment ? indentOf(line) : minIndent;
                delta[i] = updated.length() - line.length();
            }
            if (i > 0) {
                out.append('\n');
            }
            out.append(updated);
        }

        String replacement = out.toString();
        if (hasSelection) {
            return new Result(blockStart, blockEnd, replacement, blockStart, blockStart + replacement.length());
        }
        // 无选区时只涉及光标所在的单行，光标随注释标记的插入/删除平移
        int caretColumn = selStart - blockStart;
        int newColumn = caretColumn >= insertedAt[0]
                ? Math.max(insertedAt[0], caretColumn + delta[0])
                : caretColumn;
        int caret = blockStart + Math.min(newColumn, replacement.length());
        return new Result(blockStart, blockEnd, replacement, caret, caret);
    }

    private static List<Integer> targetLines(String[] lines) {
        List<Integer> nonBlank = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isBlank()) {
                nonBlank.add(i);
            }
        }
        if (!nonBlank.isEmpty()) {
            return nonBlank;
        }
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            all.add(i);
        }
        return all;
    }

    private static boolean isCommented(String line, CommentStyle style) {
        String trimmed = line.strip();
        if (!trimmed.startsWith(style.prefix)) {
            return false;
        }
        return !style.hasSuffix()
                || trimmed.length() >= style.prefix.length() + style.suffix.length() && trimmed.endsWith(style.suffix);
    }

    private static String uncommentLine(String line, CommentStyle style) {
        int indent = indentOf(line);
        String body = line.substring(indent + style.prefix.length());
        if (style.hasSuffix()) {
            String stripped = body.stripTrailing();
            body = stripped.substring(0, stripped.length() - style.suffix.length());
            if (body.endsWith(" ")) {
                body = body.substring(0, body.length() - 1);
            }
        }
        if (body.startsWith(" ")) {
            body = body.substring(1);
        }
        return line.substring(0, indent) + body;
    }

    private static String commentLine(String line, int indent, CommentStyle style) {
        String head = line.substring(0, Math.min(indent, line.length()));
        String body = line.substring(head.length());
        if (style.hasSuffix()) {
            return head + style.prefix + " " + body.stripTrailing() + " " + style.suffix;
        }
        return head + style.prefix + " " + body;
    }

    private static int minIndent(String[] lines, List<Integer> targets) {
        int min = Integer.MAX_VALUE;
        for (int i : targets) {
            min = Math.min(min, indentOf(lines[i]));
        }
        return min == Integer.MAX_VALUE ? 0 : min;
    }

    private static int indentOf(String line) {
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    private static int clamp(int value, int length) {
        return Math.max(0, Math.min(value, length));
    }
}
