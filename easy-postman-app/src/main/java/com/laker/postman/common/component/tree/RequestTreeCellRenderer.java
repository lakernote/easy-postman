package com.laker.postman.common.component.tree;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.request.model.SavedResponse;
import com.laker.postman.request.model.HttpRequestItem;


import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.laker.postman.common.constants.ModernColors;
import com.laker.postman.panel.collections.tree.CollectionTreePanel;
import com.laker.postman.service.collections.CollectionTreeNodes;
import com.laker.postman.common.component.HttpRequestDisplayMetadata;
import com.laker.postman.service.setting.SettingManager;
import com.laker.postman.util.FontsUtil;
import com.laker.postman.util.IconUtil;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import java.awt.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 自定义树节点渲染器，用于美化 JTree 的节点显示
 * 当鼠标悬浮在 GROUP 节点时，右侧显示 "+" 图标（类似 Postman）
 * 所有节点 hover 时整行显示背景色高亮
 */
public class RequestTreeCellRenderer extends DefaultTreeCellRenderer {

    private static final int ICON_SIZE = 18;
    /**
     * Swing's HTML renderer scales CSS px sizes by this factor; kept so text sizes match the former HTML labels.
     */
    private static final float HTML_PX_SCALE = 1.3f;

    /**
     * A run of text with its own font and color; a null color means the label foreground (selection aware).
     */
    record TextSegment(String text, Font font, Color color) {
    }

    /**
     * Text of the current row, painted directly: this renderer runs for every visible row on every repaint,
     * and an HTML label would be parsed into a new document each time.
     */
    private transient List<TextSegment> segments = List.of();

    private transient Icon collectionIcon;
    private transient Icon groupIcon;
    private transient Icon savedResponseIcon;
    private transient Border borderBeforeHover;
    private transient Border hoverBorder;

    public RequestTreeCellRenderer() {
        // Node names are user input and must stay literal even when they start with <html>.
        putClientProperty("html.disable", Boolean.TRUE);
    }

    /**
     * 当前鼠标悬浮的行号，-1 表示无悬浮；由外部（MouseMotionListener）更新
     */
    private int hoveredRow = -1;

    public void setHoveredRow(int row) {
        this.hoveredRow = row;
    }

    public int getHoveredRow() {
        return hoveredRow;
    }

    /**
     * "+" 图标区域宽度，距右边缘偏移：more(20) + plus(20) = 右侧40px内
     */
    public static final int ADD_BUTTON_WIDTH = 20;
    /**
     * "⋯" more 图标紧贴右边缘，宽度 20px
     */
    public static final int MORE_BUTTON_WIDTH = 20;

    /**
     * 当前渲染行是否需要显示 "+" 图标（GROUP 节点 hover 时）
     */
    private boolean showAddButton = false;
    /**
     * 当前渲染行是否需要显示 "⋯" more 图标（GROUP 节点 hover 时）
     */
    private boolean showMoreButton = false;

    /**
     * plus.svg 图标，主题适配，懒加载
     */
    private transient Icon plusIcon = null;
    /**
     * more.svg 图标，主题适配，懒加载
     */
    private transient Icon moreIcon = null;

    private Icon getPlusIcon() {
        if (plusIcon == null) {
            plusIcon = IconUtil.createThemed("icons/plus.svg", ICON_SIZE, ICON_SIZE);
        }
        return plusIcon;
    }

    private Icon getMoreIcon() {
        if (moreIcon == null) {
            moreIcon = IconUtil.createThemed("icons/more.svg", ICON_SIZE, ICON_SIZE);
        }
        return moreIcon;
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean sel, boolean expanded,
                                                  boolean leaf, int row, boolean hasFocus) {
        super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus);
        segments = List.of();
        clearHoverPadding();

        showAddButton = false;
        showMoreButton = false;

        DefaultMutableTreeNode node = (DefaultMutableTreeNode) value;
        CollectionTreeNodes.group(node).ifPresentOrElse(
                group -> renderGroupNode(node, group, row),
                () -> CollectionTreeNodes.request(node).ifPresentOrElse(
                        this::applyRequestRendering,
                        () -> CollectionTreeNodes.savedResponse(node).ifPresent(this::applySavedResponseRendering)
                )
        );

        return this;
    }

    /**
     * 两个图标总宽 + 间距，hover 时为文字预留的右侧空白
     */
    private static final int BUTTONS_RESERVED_WIDTH = ADD_BUTTON_WIDTH + MORE_BUTTON_WIDTH + 4;

    private void renderGroupNode(DefaultMutableTreeNode node, RequestGroup group, int row) {
        String groupName = group.getName();
        boolean isRootLevel = node.getParent() instanceof DefaultMutableTreeNode p &&
                CollectionTreePanel.ROOT.equals(String.valueOf(p.getUserObject()));
        boolean isHover = (row == hoveredRow);

        setIcon(isRootLevel ? getCollectionIcon() : getGroupIcon());
        setSegments(List.of(new TextSegment(textOrEmpty(groupName), getFont(), ModernColors.getTextPrimary())));

        if (isHover) {
            showAddButton = true;
            showMoreButton = true;
            applyHoverPadding();
        }
    }

    /**
     * Reserves room on the right for the two hover icons; overlong names are truncated before them.
     */
    private void applyHoverPadding() {
        Insets insets = getInsets();
        borderBeforeHover = getBorder();
        hoverBorder = BorderFactory.createEmptyBorder(
                insets.top, insets.left, insets.bottom, insets.right + BUTTONS_RESERVED_WIDTH);
        setBorder(hoverBorder);
    }

    private void clearHoverPadding() {
        if (hoverBorder != null && getBorder() == hoverBorder) {
            setBorder(borderBeforeHover);
        }
        hoverBorder = null;
    }

    /**
     * 绘制右侧 "+" 和 "⋯" 图标（GROUP hover 时）。
     * 布局（从右到左）：| more(20px) | plus(20px) |
     * 整行 hover 背景色由 JTree.paint() 统一绘制。
     */
    @Override
    protected void paintComponent(Graphics g) {
        if (segments.isEmpty()) {
            super.paintComponent(g);
            return;
        }
        paintSegments(g);
        if (!showAddButton && !showMoreButton) return;

        int w = getWidth();
        int h = getHeight();

        // more 图标：贴右边缘
        if (showMoreButton) {
            Icon more = getMoreIcon();
            int x = w - more.getIconWidth() - 2;
            int y = (h - more.getIconHeight()) / 2;
            more.paintIcon(this, g, x, y);
        }

        // plus 图标：在 more 左边
        if (showAddButton) {
            Icon plus = getPlusIcon();
            int x = w - MORE_BUTTON_WIDTH - plus.getIconWidth() - 2;
            int y = (h - plus.getIconHeight()) / 2;
            plus.paintIcon(this, g, x, y);
        }
    }

    void paintSegments(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FontsUtil.applyTextRenderingHints(g2);
            Insets insets = getInsets();
            int contentHeight = getHeight() - insets.top - insets.bottom;
            int x = insets.left;
            Icon icon = getIcon();
            if (icon != null) {
                icon.paintIcon(this, g2, x, insets.top + (contentHeight - icon.getIconHeight()) / 2);
                x += icon.getIconWidth() + getIconTextGap();
            }

            int ascent = 0;
            int descent = 0;
            for (TextSegment segment : segments) {
                FontMetrics metrics = getFontMetrics(segment.font());
                ascent = Math.max(ascent, metrics.getAscent());
                descent = Math.max(descent, metrics.getDescent());
            }
            int baseline = insets.top + (contentHeight - ascent - descent) / 2 + ascent;
            int right = getWidth() - insets.right;
            for (TextSegment segment : segments) {
                FontMetrics metrics = getFontMetrics(segment.font());
                String visible = truncate(segment.text(), metrics, right - x);
                g2.setFont(segment.font());
                g2.setColor(segment.color() == null ? getForeground() : segment.color());
                g2.drawString(visible, x, baseline);
                if (!visible.equals(segment.text())) {
                    break;
                }
                x += metrics.stringWidth(visible);
            }
        } finally {
            g2.dispose();
        }
    }

    private static String truncate(String text, FontMetrics metrics, int width) {
        if (width <= 0) {
            return "";
        }
        return SwingUtilities.layoutCompoundLabel(metrics, text, null, CENTER, LEFT, CENTER, LEFT,
                new Rectangle(0, 0, width, metrics.getHeight()), new Rectangle(), new Rectangle(), 0);
    }

    @Override
    public Dimension getPreferredSize() {
        if (segments == null || segments.isEmpty()) {
            return super.getPreferredSize();
        }
        int width = 0;
        int height = 0;
        for (TextSegment segment : segments) {
            FontMetrics metrics = getFontMetrics(segment.font());
            width += metrics.stringWidth(segment.text());
            height = Math.max(height, metrics.getHeight());
        }
        Icon icon = getIcon();
        if (icon != null) {
            width += icon.getIconWidth() + getIconTextGap();
            height = Math.max(height, icon.getIconHeight());
        }
        Insets insets = getInsets();
        // Same 3px slack as DefaultTreeCellRenderer.
        return new Dimension(width + insets.left + insets.right + 3, height + insets.top + insets.bottom);
    }

    List<TextSegment> textSegments() {
        return segments;
    }

    private void setSegments(List<TextSegment> newSegments) {
        segments = newSegments;
        setText(newSegments.stream().map(TextSegment::text).collect(Collectors.joining()));
    }

    private void applyRequestRendering(HttpRequestItem item) {
        String method = item.getMethod();
        Color methodColor;
        if (item.getProtocol().isWebSocketProtocol()) {
            method = "WS";
            methodColor = HttpRequestDisplayMetadata.protocolColor(method);
        } else {
            methodColor = HttpRequestDisplayMetadata.methodColor(method);
            method = HttpRequestDisplayMetadata.methodLabel(method);
        }
        int baseFontSize = SettingManager.getUiFontSize();
        setSegments(List.of(
                new TextSegment(method, scaledFont(Math.max(7, baseFontSize - 5)), methodColor),
                space(),
                new TextSegment(textOrEmpty(item.getName()), scaledFont(Math.max(8, baseFontSize - 4)), null)
        ));
    }

    private void applySavedResponseRendering(SavedResponse savedResponse) {
        setIcon(getSavedResponseIcon());
        int code = savedResponse.getCode();
        String timeStr = new SimpleDateFormat("MM-dd HH:mm:ss").format(new Date(savedResponse.getTimestamp()));
        int baseFontSize = SettingManager.getUiFontSize();
        setSegments(List.of(
                new TextSegment(textOrEmpty(savedResponse.getName()), scaledFont(Math.max(8, baseFontSize - 4)), null),
                space(),
                new TextSegment(String.valueOf(code), scaledFont(Math.max(7, baseFontSize - 5)), getStatusColor(code)),
                space(),
                new TextSegment(timeStr, scaledFont(Math.max(7, baseFontSize - 6)), ModernColors.getTextHint())
        ));
    }

    private TextSegment space() {
        return new TextSegment(" ", getFont(), null);
    }

    private Font scaledFont(int htmlPx) {
        return getFont().deriveFont((float) Math.round(htmlPx * HTML_PX_SCALE));
    }

    private static String textOrEmpty(String text) {
        return text == null ? "" : text;
    }

    private Icon getCollectionIcon() {
        if (collectionIcon == null) {
            collectionIcon = new FlatSVGIcon("icons/collection.svg", ICON_SIZE, ICON_SIZE);
        }
        return collectionIcon;
    }

    private Icon getGroupIcon() {
        if (groupIcon == null) {
            groupIcon = new FlatSVGIcon("icons/group.svg", ICON_SIZE, ICON_SIZE);
        }
        return groupIcon;
    }

    private Icon getSavedResponseIcon() {
        if (savedResponseIcon == null) {
            savedResponseIcon = IconUtil.createThemed("icons/save-response.svg", IconUtil.SIZE_LARGE, IconUtil.SIZE_LARGE);
        }
        return savedResponseIcon;
    }

    private static Color getStatusColor(int code) {
        if (code >= 200 && code < 300) return ModernColors.getSuccess();
        else if (code >= 300 && code < 400) return ModernColors.getInfo();
        else if (code >= 400 && code < 500) return ModernColors.getWarning();
        else if (code >= 500) return ModernColors.getError();
        return ModernColors.getNeutral();
    }
}
