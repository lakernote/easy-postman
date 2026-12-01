package com.laker.postman.common.component;

import com.formdev.flatlaf.util.UIScale;
import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.ui.FlatLineBorder;
import com.laker.postman.common.component.button.CopyButton;
import com.laker.postman.common.component.notification.NotificationCenter;
import com.laker.postman.common.constants.ModernColors;
import com.laker.postman.service.variable.VariableQuickEditService;
import com.laker.postman.service.variable.VariableResolver;
import com.laker.postman.util.CommonI18n;
import com.laker.postman.util.CommonMessageKeys;
import com.laker.postman.util.FontsUtil;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.IconUtil;
import com.laker.postman.util.MessageKeys;
import com.laker.postman.variable.VariableParser;
import com.laker.postman.variable.VariableSegment;
import com.laker.postman.variable.VariableType;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Objects;

/**
 * 变量悬浮弹窗：悬停 {{var}} 时展示变量值，并支持直接编辑或新建变量（参考 Bruno / Postman）。
 * <p>
 * 弹窗是挂在根窗格 POPUP_LAYER 上的轻量组件，鼠标移入弹窗时保持显示，点击后固定，
 * 点击值进入编辑：Enter 保存、Shift+Enter 换行、Esc 取消、失焦保存。
 */
@Slf4j
public final class VariableHoverPopup {

    private static final String INSTALLED_PROPERTY = "easyPostman.variableHover.installed";
    static final int SHOW_DELAY_MS = 300;
    static final int HIDE_DELAY_MS = 500;
    static final int SAVED_HIDE_DELAY_MS = 1500;
    private static final int STATUS_DURATION_MS = 2000;
    private static final int POPUP_WIDTH = 300;
    private static final int MAX_VALUE_ROWS = 6;

    private static final VariableHoverPopup INSTANCE = new VariableHoverPopup();
    private static volatile VariableQuickEditHandler editHandler;

    private final Timer showTimer;
    private final Timer hideTimer;
    private final Timer statusTimer;
    private final AWTEventListener globalMouseListener = this::onGlobalMouseEvent;
    private boolean globalListenerRegistered;

    private JTextComponent pendingSource;
    private VariableSegment pendingSegment;

    private JTextComponent source;
    private int anchorOffset;
    private String variableName;
    private VariableType currentType;
    private String currentValue;
    private JLayeredPane layeredPane;
    private JPanel panel;
    private JTextArea valueArea;
    private JScrollPane valueScrollPane;
    private JPanel valueBox;
    private JButton editButton;
    private JButton saveButton;
    private JButton cancelButton;
    private boolean valueHovered;
    private JLabel hintLabel;
    private String defaultHintText;
    private boolean pinned;
    private boolean editing;

    private VariableHoverPopup() {
        showTimer = new Timer(SHOW_DELAY_MS, e -> showPending());
        showTimer.setRepeats(false);
        hideTimer = new Timer(HIDE_DELAY_MS, e -> {
            if (!pinned && !editing) {
                hide();
            }
        });
        hideTimer.setRepeats(false);
        statusTimer = new Timer(STATUS_DURATION_MS, e -> restoreHint());
        statusTimer.setRepeats(false);
    }

    public static void setEditHandler(VariableQuickEditHandler handler) {
        editHandler = handler;
    }

    public static void install(JTextComponent component) {
        if (component == null || Boolean.TRUE.equals(component.getClientProperty(INSTALLED_PROPERTY))) {
            return;
        }
        component.putClientProperty(INSTALLED_PROPERTY, Boolean.TRUE);
        SourceListener listener = new SourceListener();
        component.addMouseListener(listener);
        component.addMouseMotionListener(listener);
        component.addKeyListener(listener);
        component.addHierarchyListener(listener);
    }

    static VariableHoverPopup instance() {
        return INSTANCE;
    }

    /**
     * 按真实文本布局定位鼠标下的变量片段，兼容单行输入框和多行编辑器。
     */
    public static VariableSegment segmentAt(JTextComponent component, Point point) {
        if (component == null || point == null) {
            return null;
        }
        String text = component.getText();
        if (text == null || text.isEmpty()) {
            return null;
        }
        List<VariableSegment> segments = VariableParser.getVariableSegments(text);
        if (segments.isEmpty()) {
            return null;
        }
        int pos = component.viewToModel2D(point);
        if (pos < 0) {
            return null;
        }
        for (VariableSegment segment : segments) {
            if (pos >= segment.start && pos <= segment.end && isPointWithinSegment(component, segment, point)) {
                return segment;
            }
        }
        return null;
    }

    private static boolean isPointWithinSegment(JTextComponent component, VariableSegment segment, Point point) {
        try {
            Rectangle2D start = component.modelToView2D(segment.start);
            Rectangle2D end = component.modelToView2D(segment.end);
            if (start == null || end == null) {
                return false;
            }
            if (Math.abs(start.getY() - end.getY()) >= 1) {
                // 变量跨行（自动换行）时只按模型位置判断
                return true;
            }
            return point.x >= start.getX() && point.x <= end.getX()
                    && point.y >= start.getY() && point.y <= start.getY() + start.getHeight();
        } catch (BadLocationException e) {
            return false;
        }
    }

    boolean isVisible() {
        return panel != null;
    }

    boolean isPinned() {
        return pinned;
    }

    boolean isEditing() {
        return editing;
    }

    JPanel getPanel() {
        return panel;
    }

    JTextArea getValueArea() {
        return valueArea;
    }

    String getVariableName() {
        return variableName;
    }

    // ===================== 源组件事件 =====================

    private void onSourceHover(JTextComponent component, VariableSegment segment) {
        if (segment == null) {
            cancelPendingShow(component);
            if (isVisible() && source == component && !pinned && !editing && !hideTimer.isRunning()) {
                scheduleHide(HIDE_DELAY_MS);
            }
            return;
        }
        if (isVisible() && source == component && segment.name.equals(variableName)) {
            hideTimer.stop();
            cancelPendingShow(component);
            return;
        }
        if (isVisible() && (pinned || editing)) {
            return;
        }
        if (pendingSource == component && pendingSegment != null && showTimer.isRunning()
                && pendingSegment.start == segment.start && pendingSegment.name.equals(segment.name)) {
            return;
        }
        pendingSource = component;
        pendingSegment = segment;
        showTimer.restart();
    }

    private void onSourceExited(JTextComponent component) {
        cancelPendingShow(component);
        if (isVisible() && source == component && !pinned && !editing) {
            scheduleHide(HIDE_DELAY_MS);
        }
    }

    private void onSourceInteraction(JTextComponent component) {
        cancelPendingShow(component);
        if (isVisible() && (source == component || !pinned)) {
            hide();
        }
    }

    private void onSourceHidden(JTextComponent component) {
        cancelPendingShow(component);
        if (isVisible() && source == component && !editing) {
            hide();
        }
    }

    private void cancelPendingShow(JTextComponent component) {
        if (pendingSource == component) {
            showTimer.stop();
            pendingSource = null;
            pendingSegment = null;
        }
    }

    private void showPending() {
        JTextComponent component = pendingSource;
        VariableSegment segment = pendingSegment;
        pendingSource = null;
        pendingSegment = null;
        if (component != null && segment != null && component.isShowing()) {
            showFor(component, segment);
        }
    }

    // ===================== 弹窗生命周期 =====================

    void showFor(JTextComponent component, VariableSegment segment) {
        JRootPane rootPane = SwingUtilities.getRootPane(component);
        if (rootPane == null) {
            return;
        }
        hide();
        source = component;
        anchorOffset = segment.start;
        variableName = segment.name;
        pinned = false;
        editing = false;
        layeredPane = rootPane.getLayeredPane();
        panel = new JPanel(new BorderLayout(0, UIScale.scale(6)));
        ToolWindowSurfaceStyle.applySectionCard(panel);
        renderContent();
        layeredPane.add(panel, JLayeredPane.POPUP_LAYER);
        relayout();
        registerGlobalListener();
    }

    private void scheduleHide(int delayMs) {
        hideTimer.setInitialDelay(delayMs);
        hideTimer.restart();
    }

    void hide() {
        hideTimer.stop();
        statusTimer.stop();
        if (panel == null) {
            return;
        }
        if (editing) {
            commitEdit(false);
        }
        JLayeredPane pane = layeredPane;
        Rectangle bounds = panel.getBounds();
        pane.remove(panel);
        pane.repaint(bounds);
        panel = null;
        valueArea = null;
        valueScrollPane = null;
        valueBox = null;
        editButton = null;
        saveButton = null;
        cancelButton = null;
        valueHovered = false;
        hintLabel = null;
        defaultHintText = null;
        layeredPane = null;
        source = null;
        variableName = null;
        pinned = false;
        editing = false;
        unregisterGlobalListener();
    }

    private void registerGlobalListener() {
        if (!globalListenerRegistered) {
            Toolkit.getDefaultToolkit().addAWTEventListener(globalMouseListener,
                    AWTEvent.MOUSE_EVENT_MASK | AWTEvent.MOUSE_MOTION_EVENT_MASK | AWTEvent.MOUSE_WHEEL_EVENT_MASK);
            globalListenerRegistered = true;
        }
    }

    private void unregisterGlobalListener() {
        if (globalListenerRegistered) {
            Toolkit.getDefaultToolkit().removeAWTEventListener(globalMouseListener);
            globalListenerRegistered = false;
        }
    }

    private void onGlobalMouseEvent(AWTEvent event) {
        if (!(event instanceof MouseEvent mouseEvent) || panel == null) {
            return;
        }
        Component component = mouseEvent.getComponent();
        boolean insidePopup = isInsidePopup(component) || isPointInside(mouseEvent, panel);
        switch (mouseEvent.getID()) {
            case MouseEvent.MOUSE_ENTERED, MouseEvent.MOUSE_MOVED, MouseEvent.MOUSE_DRAGGED -> {
                setValueHovered(isPointInside(mouseEvent, valueBox));
                if (insidePopup) {
                    hideTimer.stop();
                } else if (component != source && !pinned && !editing && !hideTimer.isRunning()) {
                    scheduleHide(HIDE_DELAY_MS);
                }
            }
            case MouseEvent.MOUSE_PRESSED -> {
                if (insidePopup) {
                    pinned = true;
                    hideTimer.stop();
                } else if (component != source) {
                    hide();
                }
            }
            case MouseEvent.MOUSE_WHEEL -> {
                // 弹窗不跟随源组件滚动，滚动后锚点失效，直接关闭（编辑中会先保存）
                if (!insidePopup) {
                    hide();
                }
            }
            default -> {
                // ignore
            }
        }
    }

    /**
     * 弹窗里没有鼠标监听的区域（留白、普通标签）收到的事件会被 AWT 投递给窗口本身，
     * 只看事件组件会误判为"已离开弹窗"，因此按屏幕坐标判断。
     */
    private static boolean isPointInside(MouseEvent event, JComponent target) {
        Component component = event.getComponent();
        if (target == null || component == null || !target.isShowing() || !component.isShowing()) {
            return false;
        }
        Point point = SwingUtilities.convertPoint(component, event.getPoint(), target);
        return target.contains(point);
    }

    boolean isHidePending() {
        return hideTimer.isRunning();
    }

    private boolean isInsidePopup(Component component) {
        if (component == null || panel == null) {
            return false;
        }
        if (SwingUtilities.isDescendingFrom(component, panel)) {
            return true;
        }
        // 下拉框等弹出菜单不在弹窗层级内，按其触发组件判断
        Component current = component;
        while (current != null) {
            if (current instanceof JPopupMenu popupMenu) {
                Component invoker = popupMenu.getInvoker();
                return invoker != null && SwingUtilities.isDescendingFrom(invoker, panel);
            }
            current = current.getParent();
        }
        return false;
    }

    private void relayout() {
        if (panel == null || layeredPane == null || source == null) {
            return;
        }
        Dimension size = panel.getPreferredSize();
        int margin = UIScale.scale(4);
        int width = Math.min(size.width, Math.max(0, layeredPane.getWidth() - margin * 2));
        int height = size.height;
        Rectangle anchor = anchorBounds();
        int x = Math.max(margin, Math.min(anchor.x, layeredPane.getWidth() - width - margin));
        int y = anchor.y + anchor.height + margin;
        if (y + height > layeredPane.getHeight() - margin && anchor.y - height - margin >= margin) {
            y = anchor.y - height - margin;
        }
        panel.setBounds(x, y, width, height);
        panel.revalidate();
        panel.repaint();
    }

    private Rectangle anchorBounds() {
        try {
            if (source.isShowing() && anchorOffset <= source.getDocument().getLength()) {
                Rectangle2D view = source.modelToView2D(anchorOffset);
                if (view != null) {
                    Rectangle rect = view.getBounds();
                    return SwingUtilities.convertRectangle(source, rect, layeredPane);
                }
            }
        } catch (BadLocationException e) {
            log.debug("Failed to locate variable popup anchor", e);
        }
        Rectangle current = panel.getBounds();
        return new Rectangle(current.x, current.y - UIScale.scale(4), 0, 0);
    }

    // ===================== 内容渲染 =====================

    private void renderContent() {
        panel.removeAll();

        currentType = VariableResolver.getVariableType(variableName);
        currentValue = VariableResolver.resolveVariable(variableName);
        boolean defined = currentType != null && currentValue != null;

        panel.add(createHeader(defined), BorderLayout.NORTH);
        panel.add(defined ? createValueSection() : createUndefinedSection(), BorderLayout.CENTER);
        panel.revalidate();
        panel.repaint();
    }

    private JComponent createHeader(boolean defined) {
        JPanel header = new JPanel(new BorderLayout(UIScale.scale(8), 0));
        header.setOpaque(false);
        Color color = defined ? currentType.getColor() : ModernColors.getError();
        String typeText = defined
                ? currentType.getIconSymbol() + " " + currentType.getDisplayName()
                : "x " + I18nUtil.getMessage(MessageKeys.VARIABLE_TYPE_UNDEFINED);
        JLabel typeLabel = new JLabel(typeText);
        typeLabel.setName("variableHoverType");
        if (defined) {
            // 作用域名称（环境 / 分组）可能很长，放到提示里，不挤占标题栏
            typeLabel.setToolTipText(scopeName());
        }
        typeLabel.setForeground(color);
        typeLabel.setFont(FontsUtil.getDefaultFontWithOffset(Font.BOLD, -2));
        JLabel nameLabel = new JLabel(variableName);
        nameLabel.setFont(FontsUtil.getDefaultFontWithOffset(Font.BOLD, -1));
        nameLabel.setForeground(color);
        nameLabel.setToolTipText(variableName);

        JPanel titles = new JPanel(new BorderLayout(UIScale.scale(8), 0));
        titles.setOpaque(false);
        titles.add(typeLabel, BorderLayout.WEST);
        titles.add(nameLabel, BorderLayout.CENTER);
        header.add(titles, BorderLayout.CENTER);

        if (defined) {
            JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, UIScale.scale(2), 0));
            actions.setOpaque(false);
            actions.add(createCopyButton());
            VariableQuickEditHandler handler = editHandler;
            if (handler != null && handler.canOpenManager(currentType)) {
                actions.add(createOpenManagerButton(handler));
            }
            header.add(actions, BorderLayout.EAST);
        }
        header.setPreferredSize(new Dimension(contentWidth(), header.getPreferredSize().height));
        return header;
    }

    private String scopeName() {
        VariableQuickEditHandler handler = editHandler;
        if (handler == null) {
            return null;
        }
        try {
            String scope = handler.scopeName(variableName, currentType);
            return scope == null || scope.isBlank() ? null : scope.strip();
        } catch (RuntimeException e) {
            log.debug("Failed to resolve variable scope name: {}", variableName, e);
            return null;
        }
    }

    private JButton createCopyButton() {
        CopyButton button = new CopyButton();
        button.setName("variableHoverCopy");
        button.addActionListener(e -> copyValue());
        return button;
    }

    void copyValue() {
        String value = editing && valueArea != null ? valueArea.getText() : currentValue;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value == null ? "" : value), null);
            showStatus(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_COPIED));
        } catch (IllegalStateException | HeadlessException e) {
            log.debug("Failed to copy variable value", e);
        }
    }

    private JButton createOpenManagerButton(VariableQuickEditHandler handler) {
        JButton button = new JButton(IconUtil.createThemed(managerIconPath(currentType), IconUtil.SIZE_SMALL, IconUtil.SIZE_SMALL));
        button.setName("variableHoverOpenManager");
        button.setToolTipText(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_OPEN_MANAGER));
        button.setFocusable(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.addActionListener(e -> {
            String name = variableName;
            VariableType type = currentType;
            hide();
            try {
                handler.openManager(name, type);
            } catch (RuntimeException ex) {
                log.warn("Failed to open variable manager for {}", name, ex);
            }
        });
        return button;
    }

    private static String managerIconPath(VariableType type) {
        return switch (type) {
            case GROUP -> "icons/group.svg";
            case GLOBAL -> "icons/global-variables.svg";
            default -> "icons/environments.svg";
        };
    }

    private static int contentWidth() {
        return UIScale.scale(POPUP_WIDTH) - UIScale.scale(20) - 2;
    }

    private JComponent createValueSection() {
        JPanel section = new JPanel(new BorderLayout(0, UIScale.scale(4)));
        section.setOpaque(false);
        boolean editable = editHandler != null && VariableQuickEditService.isEditable(currentType);

        valueArea = new JTextArea(currentValue);
        valueArea.setName("variableHoverValue");
        valueArea.setLineWrap(true);
        valueArea.setWrapStyleWord(false);
        valueArea.setEditable(false);
        valueArea.setOpaque(false);
        valueArea.setFont(FontsUtil.getMonospacedFontWithOffset(Font.PLAIN, -1));
        valueArea.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(3), UIScale.scale(6), UIScale.scale(3), UIScale.scale(2)));
        valueArea.putClientProperty("JTextField.placeholderText", I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_EMPTY_VALUE));
        valueArea.setCaretPosition(0);

        valueScrollPane = new JScrollPane(valueArea,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        valueScrollPane.setBorder(BorderFactory.createEmptyBorder());
        valueScrollPane.setOpaque(false);
        valueScrollPane.getViewport().setOpaque(false);

        // 圆角输入框：与 URL 等输入框的弧度一致，背景由容器按圆角绘制
        valueBox = new JPanel(new BorderLayout());
        valueBox.setName("variableHoverValueBox");
        valueBox.putClientProperty(FlatClientProperties.STYLE, "arc: " + inputArc());
        valueBox.setBackground(uiColor("TextField.background", ModernColors.getInputBackgroundColor()));
        valueBox.add(valueScrollPane, BorderLayout.CENTER);
        if (editable) {
            valueBox.add(createValueActions(), BorderLayout.EAST);
        }
        updateValueBoxBorder();
        updateValueAreaSize();
        section.add(valueBox, BorderLayout.CENTER);

        JPanel south = new JPanel();
        south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
        south.setOpaque(false);
        JLabel resolvedLabel = createResolvedLabel();
        if (resolvedLabel != null) {
            south.add(resolvedLabel);
            south.add(Box.createVerticalStrut(UIScale.scale(2)));
        }

        String hint = null;
        if (editable) {
            valueArea.setToolTipText(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_CLICK_TO_EDIT));
            valueArea.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            valueArea.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (!editing) {
                        beginEdit(valueArea.viewToModel2D(e.getPoint()));
                    }
                }
            });
            installEditorBindings();
        } else {
            String reasonKey = VariableQuickEditService.readOnlyReasonKey(currentType);
            if (reasonKey != null) {
                hint = I18nUtil.getMessage(reasonKey);
            }
        }
        defaultHintText = hint == null ? "" : hint;
        hintLabel = createHintLabel(defaultHintText);
        hintLabel.setName("variableHoverHint");
        hintLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        hintLabel.setVisible(hint != null);
        south.add(hintLabel);
        section.add(south, BorderLayout.SOUTH);
        return section;
    }

    /**
     * 输入框右侧操作区：平时悬停显示铅笔，编辑中显示保存 / 取消；宽度固定，切换状态时文本不重排。
     */
    private JComponent createValueActions() {
        editButton = createValueActionButton("variableHoverEdit", "icons/edit.svg",
                I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_CLICK_TO_EDIT), null);
        editButton.addActionListener(e -> beginEdit());
        saveButton = createValueActionButton("variableHoverSave", "icons/check.svg",
                CommonI18n.get(CommonMessageKeys.BUTTON_SAVE) + " (Enter)", ModernColors.getSuccess());
        saveButton.addActionListener(e -> commitFromKeyboard());
        cancelButton = createValueActionButton("variableHoverCancel", "icons/close.svg",
                CommonI18n.get(CommonMessageKeys.BUTTON_CANCEL) + " (Esc)", null);
        cancelButton.addActionListener(e -> revertEdit());

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actions.setOpaque(false);
        actions.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(1), 0, 0, UIScale.scale(2)));
        actions.add(editButton);
        actions.add(saveButton);
        actions.add(cancelButton);
        Dimension buttonSize = saveButton.getPreferredSize();
        Insets actionInsets = actions.getInsets();
        actions.setPreferredSize(new Dimension(buttonSize.width * 2 + actionInsets.left + actionInsets.right,
                buttonSize.height + actionInsets.top + actionInsets.bottom));
        updateValueActions();

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.add(actions, BorderLayout.NORTH);
        return wrapper;
    }

    private JButton createValueActionButton(String name, String iconPath, String tooltip, Color iconColor) {
        int iconSize = UIScale.scale(14);
        JButton button = new JButton(iconColor == null
                ? IconUtil.createThemed(iconPath, iconSize, iconSize)
                : IconUtil.createColored(iconPath, iconSize, iconSize, iconColor));
        button.setName(name);
        button.setToolTipText(tooltip);
        button.setFocusable(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.putClientProperty(FlatClientProperties.BUTTON_TYPE, FlatClientProperties.BUTTON_TYPE_TOOLBAR_BUTTON);
        button.putClientProperty(FlatClientProperties.STYLE, "margin: 2,2,2,2");
        return button;
    }

    private void updateValueActions() {
        if (editButton == null) {
            return;
        }
        editButton.setVisible(!editing && valueHovered);
        saveButton.setVisible(editing);
        cancelButton.setVisible(editing);
    }

    private void setValueHovered(boolean hovered) {
        if (valueHovered == hovered) {
            return;
        }
        valueHovered = hovered;
        updateValueBoxBorder();
        updateValueActions();
    }

    private void updateValueBoxBorder() {
        if (valueBox == null) {
            return;
        }
        Color color;
        if (editing) {
            color = uiColor("Component.focusedBorderColor", ModernColors.getPrimary());
        } else if (valueHovered && editButton != null) {
            color = uiColor("Button.hoverBorderColor", ModernColors.getPrimary());
        } else {
            color = uiColor("Component.borderColor", ModernColors.getBorderMediumColor());
        }
        // FlatLineBorder 会自行按 UI 缩放换算 insets
        valueBox.setBorder(new FlatLineBorder(new Insets(1, 1, 1, 1), color, 1f, inputArc()));
        valueBox.repaint();
    }

    private static int inputArc() {
        int arc = UIManager.getInt("Component.arc");
        return arc > 0 ? arc : 8;
    }

    private static Color uiColor(String key, Color fallback) {
        Color color = UIManager.getColor(key);
        return color != null ? color : fallback;
    }

    /**
     * ✕：放弃本次修改，回到只读展示，弹窗保持打开。
     */
    private void revertEdit() {
        if (!editing) {
            return;
        }
        editing = false;
        renderContent();
        relayout();
    }

    /**
     * 值里引用了其他变量时展示最终解析结果，方便确认实际发送的内容。
     */
    private JLabel createResolvedLabel() {
        if (currentValue == null || !currentValue.contains("{{")) {
            return null;
        }
        String resolved;
        try {
            resolved = VariableResolver.resolve(currentValue);
        } catch (RuntimeException e) {
            log.debug("Failed to resolve nested variable value: {}", variableName, e);
            return null;
        }
        if (resolved == null || resolved.equals(currentValue)) {
            return null;
        }
        String singleLine = resolved.replace("\r", "").replace('\n', ' ');
        JLabel label = new JLabel(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_RESOLVED, singleLine));
        label.setName("variableHoverResolved");
        label.setFont(FontsUtil.getMonospacedFontWithOffset(Font.PLAIN, -2));
        label.setForeground(ModernColors.getTextHint());
        label.setToolTipText(resolved);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension size = new Dimension(contentWidth(), label.getPreferredSize().height);
        label.setPreferredSize(size);
        label.setMaximumSize(size);
        return label;
    }

    private void showStatus(String text) {
        if (hintLabel == null) {
            return;
        }
        hintLabel.setText("✓ " + text);
        hintLabel.setForeground(ModernColors.getSuccess());
        hintLabel.setVisible(true);
        statusTimer.restart();
        relayout();
    }

    private void restoreHint() {
        if (hintLabel == null) {
            return;
        }
        String text = editing ? I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_EDIT_HINT) : defaultHintText;
        hintLabel.setText(text);
        hintLabel.setForeground(ModernColors.getTextHint());
        hintLabel.setVisible(text != null && !text.isEmpty());
        relayout();
    }

    private void installEditorBindings() {
        InputMap inputMap = valueArea.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap actionMap = valueArea.getActionMap();
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "variableHover.commit");
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "variableHover.newline");
        inputMap.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "variableHover.cancel");
        actionMap.put("variableHover.commit", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                commitFromKeyboard();
            }
        });
        actionMap.put("variableHover.newline", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (editing) {
                    valueArea.replaceSelection("\n");
                }
            }
        });
        actionMap.put("variableHover.cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelEdit();
            }
        });
        valueArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                if (editing && !e.isTemporary()) {
                    commitEdit(true);
                }
            }
        });
        valueArea.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onValueTextChanged();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onValueTextChanged();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onValueTextChanged();
            }
        });
    }

    private void onValueTextChanged() {
        if (editing) {
            SwingUtilities.invokeLater(() -> {
                if (editing && valueArea != null) {
                    updateValueAreaSize();
                    relayout();
                }
            });
        }
    }

    private void updateValueAreaSize() {
        Insets boxInsets = valueBox.getInsets();
        int actionsWidth = 0;
        if (valueBox.getComponentCount() > 1) {
            actionsWidth = valueBox.getComponent(1).getPreferredSize().width;
        }
        int width = contentWidth() - boxInsets.left - boxInsets.right - actionsWidth;
        valueArea.setSize(new Dimension(width, Short.MAX_VALUE));
        int lineHeight = valueArea.getFontMetrics(valueArea.getFont()).getHeight();
        Insets insets = valueArea.getInsets();
        int maxHeight = lineHeight * MAX_VALUE_ROWS + insets.top + insets.bottom;
        int height = Math.min(valueArea.getPreferredSize().height, maxHeight);
        valueScrollPane.setPreferredSize(new Dimension(width, height));
    }

    void beginEdit() {
        beginEdit(-1);
    }

    private void beginEdit(int caretPosition) {
        if (valueArea == null || editHandler == null || !VariableQuickEditService.isEditable(currentType)) {
            return;
        }
        editing = true;
        pinned = true;
        hideTimer.stop();
        valueArea.setEditable(true);
        valueArea.setToolTipText(null);
        updateValueBoxBorder();
        updateValueActions();
        // 可编辑后文本区会为光标预留宽度，刚好排满的一行可能折行，需按编辑态重新计算高度
        updateValueAreaSize();
        if (hintLabel != null) {
            hintLabel.setText(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_EDIT_HINT));
            hintLabel.setForeground(ModernColors.getTextHint());
            hintLabel.setVisible(true);
        }
        int length = valueArea.getDocument().getLength();
        valueArea.setCaretPosition(caretPosition >= 0 && caretPosition <= length ? caretPosition : length);
        valueArea.requestFocusInWindow();
        // DefaultCaret only becomes visible on focus gain for editable components; the click focused it while read-only.
        showCaret();
        SwingUtilities.invokeLater(this::showCaret);
        relayout();
    }

    private void showCaret() {
        if (editing && valueArea != null) {
            valueArea.getCaret().setVisible(true);
            valueArea.getCaret().setSelectionVisible(true);
        }
    }

    /**
     * Enter：保存后留在弹窗里显示"已保存"，鼠标不在弹窗内时短暂延迟后自动关闭；值未变化则直接关闭。
     */
    void commitFromKeyboard() {
        JTextComponent target = source;
        SaveOutcome outcome = commitEdit(true);
        if (outcome != SaveOutcome.SAVED || panel == null) {
            hide();
        } else {
            pinned = false;
            scheduleHide(SAVED_HIDE_DELAY_MS);
        }
        if (target != null) {
            target.requestFocusInWindow();
        }
    }

    private void cancelEdit() {
        JTextComponent target = source;
        editing = false;
        hide();
        if (target != null) {
            target.requestFocusInWindow();
        }
    }

    private enum SaveOutcome {
        UNCHANGED, SAVED, FAILED
    }

    private SaveOutcome commitEdit(boolean rerender) {
        if (!editing) {
            return SaveOutcome.UNCHANGED;
        }
        editing = false;
        String newValue = valueArea.getText();
        SaveOutcome outcome = SaveOutcome.UNCHANGED;
        if (!Objects.equals(newValue, currentValue)) {
            boolean saved = invokeSafely(() -> editHandler.update(variableName, currentType, newValue));
            if (!saved) {
                NotificationCenter.showError(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_SAVE_FAILED));
            }
            outcome = saved ? SaveOutcome.SAVED : SaveOutcome.FAILED;
            repaintSource();
        }
        if (rerender && panel != null) {
            renderContent();
            relayout();
            if (outcome == SaveOutcome.SAVED) {
                showStatus(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_SAVED));
            }
        }
        return outcome;
    }

    private JComponent createUndefinedSection() {
        JPanel section = new JPanel(new GridBagLayout());
        section.setOpaque(false);
        VariableQuickEditHandler handler = editHandler;
        List<VariableQuickEditHandler.CreateTarget> targets = handler == null ? List.of() : handler.createTargets();
        if (targets.isEmpty()) {
            JLabel label = createHintLabel(I18nUtil.getMessage(MessageKeys.VARIABLE_TYPE_UNDEFINED));
            section.add(label);
            return section;
        }

        JComboBox<VariableQuickEditHandler.CreateTarget> targetCombo =
                new JComboBox<>(targets.toArray(new VariableQuickEditHandler.CreateTarget[0]));
        targetCombo.setName("variableHoverTarget");
        targetCombo.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -1));
        JTextField valueField = new JTextField();
        valueField.setName("variableHoverNewValue");
        valueField.setFont(FontsUtil.getMonospacedFontWithOffset(Font.PLAIN, -1));
        JButton addButton = new JButton(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_ADD));
        addButton.setName("variableHoverAdd");
        addButton.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -1));

        ActionListener addAction = e -> {
            VariableQuickEditHandler.CreateTarget target =
                    (VariableQuickEditHandler.CreateTarget) targetCombo.getSelectedItem();
            if (target == null) {
                return;
            }
            String value = valueField.getText();
            boolean saved = invokeSafely(() -> editHandler.create(variableName, target.type(), value));
            if (!saved) {
                NotificationCenter.showError(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_SAVE_FAILED));
                return;
            }
            repaintSource();
            renderContent();
            relayout();
            showStatus(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_SAVED));
        };
        addButton.addActionListener(addAction);
        valueField.addActionListener(addAction);
        valueField.getInputMap(JComponent.WHEN_FOCUSED)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "variableHover.cancel");
        valueField.getActionMap().put("variableHover.cancel", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelEdit();
            }
        });

        int gap = UIScale.scale(6);
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = 0;
        c.gridx = 0;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(0, 0, gap, gap);
        JLabel addToLabel = new JLabel(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_ADD_TO));
        addToLabel.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -1));
        section.add(addToLabel, c);
        c.gridx = 1;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.insets = new Insets(0, 0, gap, 0);
        section.add(targetCombo, c);

        c.gridy = 1;
        c.gridx = 0;
        c.gridwidth = 2;
        c.insets = new Insets(0, 0, 0, gap);
        section.add(valueField, c);
        c.gridx = 2;
        c.gridwidth = 1;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets(0, 0, 0, 0);
        section.add(addButton, c);

        section.setPreferredSize(new Dimension(contentWidth(), section.getPreferredSize().height));
        return section;
    }

    private JLabel createHintLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontsUtil.getDefaultFontWithOffset(Font.PLAIN, -2));
        label.setForeground(ModernColors.getTextHint());
        return label;
    }

    private void repaintSource() {
        if (source != null) {
            source.repaint();
        }
    }

    private boolean invokeSafely(java.util.function.BooleanSupplier action) {
        if (editHandler == null) {
            return false;
        }
        try {
            return action.getAsBoolean();
        } catch (Exception e) {
            log.error("Failed to save variable from hover popup: {}", variableName, e);
            return false;
        }
    }

    private static final class SourceListener extends MouseAdapter implements KeyListener, HierarchyListener {

        @Override
        public void mouseMoved(MouseEvent e) {
            if (!(e.getComponent() instanceof JTextComponent component)) {
                return;
            }
            VariableSegment segment = segmentAt(component, e.getPoint());
            INSTANCE.onSourceHover(component, segment);
        }

        @Override
        public void mouseExited(MouseEvent e) {
            if (e.getComponent() instanceof JTextComponent component) {
                INSTANCE.onSourceExited(component);
            }
        }

        @Override
        public void mousePressed(MouseEvent e) {
            if (e.getComponent() instanceof JTextComponent component) {
                INSTANCE.onSourceInteraction(component);
            }
        }

        @Override
        public void keyPressed(KeyEvent e) {
            if (isModifierKey(e.getKeyCode())) {
                return;
            }
            if (e.getComponent() instanceof JTextComponent component) {
                INSTANCE.onSourceInteraction(component);
            }
        }

        private static boolean isModifierKey(int keyCode) {
            return keyCode == KeyEvent.VK_SHIFT || keyCode == KeyEvent.VK_CONTROL
                    || keyCode == KeyEvent.VK_ALT || keyCode == KeyEvent.VK_META
                    || keyCode == KeyEvent.VK_ALT_GRAPH;
        }

        @Override
        public void keyTyped(KeyEvent e) {
            // no-op
        }

        @Override
        public void keyReleased(KeyEvent e) {
            // no-op
        }

        @Override
        public void hierarchyChanged(HierarchyEvent e) {
            if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0
                    && e.getComponent() instanceof JTextComponent component
                    && !component.isShowing()) {
                INSTANCE.onSourceHidden(component);
            }
        }
    }
}
