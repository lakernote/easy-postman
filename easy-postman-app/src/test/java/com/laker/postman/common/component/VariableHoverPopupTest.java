package com.laker.postman.common.component;

import com.laker.postman.service.variable.RequestExecutionContext;
import com.laker.postman.service.variable.RequestExecutionScope;
import com.laker.postman.test.AbstractSwingUiTest;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import com.laker.postman.variable.VariableParser;
import com.laker.postman.variable.VariableSegment;
import com.laker.postman.variable.VariableType;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.testng.Assert.*;

public class VariableHoverPopupTest extends AbstractSwingUiTest {

    private JFrame frame;

    @AfterMethod(alwaysRun = true)
    public void tearDown() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            VariableHoverPopup.instance().hide();
            VariableHoverPopup.setEditHandler(null);
            RequestExecutionContext.clearCurrentScope();
            if (frame != null) {
                frame.dispose();
                frame = null;
            }
        });
    }

    @Test
    public void shouldLocateVariableSegmentUnderMouse() throws Exception {
        onEdt(() -> {
            EasyTextField field = showField("{{host}}/api");
            Rectangle2D start = modelToView(field, 2);
            Point onVariable = new Point((int) start.getX() + 1, (int) start.getCenterY());
            VariableSegment segment = VariableHoverPopup.segmentAt(field, onVariable);
            assertNotNull(segment);
            assertEquals(segment.name, "host");

            Rectangle2D plain = modelToView(field, 10);
            assertNull(VariableHoverPopup.segmentAt(field, new Point((int) plain.getX() + 1, (int) plain.getCenterY())));
        });
    }

    @Test
    public void shouldEditDefinedVariableAndSaveThroughHandler() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>(Map.of("host", "localhost"));
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            RecordingHandler handler = new RecordingHandler(groupVariables);
            VariableHoverPopup.setEditHandler(handler);

            EasyTextField field = showField("{{host}}/api");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            assertTrue(popup.isVisible());
            assertEquals(popup.getValueArea().getText(), "localhost");
            assertFalse(popup.getValueArea().isEditable());

            popup.beginEdit();
            assertTrue(popup.isEditing());
            assertTrue(popup.isPinned());
            assertTrue(popup.getValueArea().isEditable());
            assertTrue(popup.getValueArea().getCaret().isVisible());

            popup.getValueArea().setText("example.com");
            popup.commitFromKeyboard();

            assertEquals(handler.updates, List.of("host|GROUP|example.com"));
            assertTrue(popup.isVisible(), "popup stays briefly to confirm the save");
            assertFalse(popup.isEditing());
            assertFalse(popup.isPinned());
            assertEquals(popup.getValueArea().getText(), "example.com");
            JLabel hint = findByName(popup.getPanel(), "variableHoverHint", JLabel.class);
            assertTrue(hint.getText().contains(I18nUtil.getMessage(MessageKeys.VARIABLE_HOVER_SAVED)));
        });
    }

    @Test
    public void shouldCloseWithoutSavingWhenValueUnchanged() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>(Map.of("host", "localhost"));
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            RecordingHandler handler = new RecordingHandler(groupVariables);
            VariableHoverPopup.setEditHandler(handler);

            EasyTextField field = showField("{{host}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));
            popup.beginEdit();
            popup.commitFromKeyboard();

            assertTrue(handler.updates.isEmpty());
            assertFalse(popup.isVisible());
        });
    }

    @Test
    public void shouldToggleValueActionsAndRevertWithCancelButton() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>(Map.of("host", "localhost"));
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            RecordingHandler handler = new RecordingHandler(groupVariables);
            VariableHoverPopup.setEditHandler(handler);

            EasyTextField field = showField("{{host}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            JButton edit = findByName(popup.getPanel(), "variableHoverEdit", JButton.class);
            JButton save = findByName(popup.getPanel(), "variableHoverSave", JButton.class);
            JButton cancel = findByName(popup.getPanel(), "variableHoverCancel", JButton.class);
            assertNotNull(edit);
            assertFalse(save.isVisible());
            assertFalse(cancel.isVisible());
            assertFalse(edit.isFocusable());

            edit.doClick();
            assertTrue(popup.isEditing());
            assertFalse(edit.isVisible());
            assertTrue(save.isVisible());
            assertTrue(cancel.isVisible());

            popup.getValueArea().setText("changed");
            cancel.doClick();
            assertTrue(handler.updates.isEmpty());
            assertTrue(popup.isVisible(), "cancel keeps the popup open in read-only mode");
            assertFalse(popup.isEditing());
            assertEquals(popup.getValueArea().getText(), "localhost");

            popup.beginEdit();
            popup.getValueArea().setText("example.com");
            findByName(popup.getPanel(), "variableHoverSave", JButton.class).doClick();
            assertEquals(handler.updates, List.of("host|GROUP|example.com"));
        });
    }

    @Test
    public void shouldStayOpenWhenHoveringBlankPopupAreaDeliveredToWindow() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>(Map.of("host", "localhost"));
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            VariableHoverPopup.setEditHandler(new RecordingHandler(groupVariables));

            EasyTextField field = showField("{{host}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));
            JPanel panel = popup.getPanel();
            panel.validate();

            Point insidePopup = SwingUtilities.convertPoint(panel, 2, 2, frame);
            frame.dispatchEvent(new MouseEvent(frame, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                    insidePopup.x, insidePopup.y, 0, false));
            assertFalse(popup.isHidePending(), "mouse over the popup padding must not schedule hide");

            Point outside = SwingUtilities.convertPoint(panel, panel.getWidth() + 20, panel.getHeight() + 20, frame);
            frame.dispatchEvent(new MouseEvent(frame, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                    outside.x, outside.y, 0, false));
            assertTrue(popup.isHidePending());
        });
    }

    @Test
    public void shouldNotShowEditActionsForReadOnlyVariables() throws Exception {
        onEdt(() -> {
            VariableHoverPopup.setEditHandler(new RecordingHandler(new LinkedHashMap<>()));
            EasyTextField field = showField("{{$timestamp}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            assertNull(findByName(popup.getPanel(), "variableHoverEdit", JButton.class));
            assertNull(findByName(popup.getPanel(), "variableHoverSave", JButton.class));
        });
    }

    @Test
    public void shouldShowScopeNameResolvedValueAndActions() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>();
            groupVariables.put("host", "example.com");
            groupVariables.put("baseUrl", "https://{{host}}/api");
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            RecordingHandler handler = new RecordingHandler(groupVariables);
            VariableHoverPopup.setEditHandler(handler);

            EasyTextField field = showField("{{baseUrl}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            JLabel typeLabel = findByName(popup.getPanel(), "variableHoverType", JLabel.class);
            assertFalse(typeLabel.getText().contains("Users"), typeLabel.getText());
            assertEquals(typeLabel.getToolTipText(), "Users");
            JLabel resolved = findByName(popup.getPanel(), "variableHoverResolved", JLabel.class);
            assertNotNull(resolved);
            assertTrue(resolved.getText().contains("https://example.com/api"), resolved.getText());
            assertNotNull(findByName(popup.getPanel(), "variableHoverCopy", JButton.class));

            findByName(popup.getPanel(), "variableHoverOpenManager", JButton.class).doClick();
            assertEquals(handler.openedManagers, List.of("baseUrl|GROUP"));
            assertFalse(popup.isVisible());
        });
    }

    @Test
    public void shouldHideResolvedLineWhenValueHasNoNestedVariables() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>(Map.of("host", "localhost"));
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            VariableHoverPopup.setEditHandler(new RecordingHandler(groupVariables));

            EasyTextField field = showField("{{host}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            assertNull(findByName(popup.getPanel(), "variableHoverResolved", JLabel.class));
        });
    }

    @Test
    public void shouldNotEnterEditModeForReadOnlyVariables() throws Exception {
        onEdt(() -> {
            VariableHoverPopup.setEditHandler(new RecordingHandler(new LinkedHashMap<>()));
            EasyTextField field = showField("{{$timestamp}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));

            assertTrue(popup.isVisible());
            popup.beginEdit();
            assertFalse(popup.isEditing());
            assertFalse(popup.getValueArea().isEditable());
        });
    }

    @Test
    public void shouldCreateUndefinedVariableFromPopup() throws Exception {
        onEdt(() -> {
            Map<String, String> groupVariables = new LinkedHashMap<>();
            RecordingHandler handler = new RecordingHandler(groupVariables);
            VariableHoverPopup.setEditHandler(handler);

            EasyTextField field = showField("{{orderId}}");
            VariableHoverPopup popup = VariableHoverPopup.instance();
            popup.showFor(field, firstSegment(field));
            assertNull(popup.getValueArea());

            JTextField valueField = findByName(popup.getPanel(), "variableHoverNewValue", JTextField.class);
            JButton addButton = findByName(popup.getPanel(), "variableHoverAdd", JButton.class);
            valueField.setText("1001");
            addButton.doClick();

            assertEquals(handler.creates, List.of("orderId|GROUP|1001"));
            assertNotNull(popup.getValueArea(), "popup should switch to the defined-variable view");
            assertEquals(popup.getValueArea().getText(), "1001");
        });
    }

    @Test
    public void shouldSuppressHtmlTooltipWhileHoverPopupHandlesVariable() throws Exception {
        onEdt(() -> {
            EasyTextField field = showField("{{host}}");
            Rectangle2D view;
            try {
                view = field.modelToView2D(3);
            } catch (javax.swing.text.BadLocationException e) {
                throw new IllegalStateException(e);
            }
            Point point = new Point((int) view.getCenterX(), (int) view.getCenterY());
            MouseEvent event = new MouseEvent(field, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0,
                    point.x, point.y, 0, false);

            assertNull(field.getToolTipText(event));

            // 表格渲染器收不到鼠标事件，弹窗不可用，保留原 HTML tooltip
            CellRendererPane rendererPane = new CellRendererPane();
            rendererPane.add(field);
            assertNotNull(field.getToolTipText(event));
        });
    }

    private EasyTextField showField(String text) {
        frame = new JFrame();
        EasyTextField field = new EasyTextField(text, 30);
        JPanel content = new JPanel(new BorderLayout());
        content.add(field, BorderLayout.NORTH);
        content.setPreferredSize(new Dimension(500, 300));
        frame.setContentPane(content);
        frame.pack();
        frame.setVisible(true);
        return field;
    }

    private static VariableSegment firstSegment(EasyTextField field) {
        return VariableParser.getVariableSegments(field.getText()).get(0);
    }

    private static Rectangle2D modelToView(EasyTextField field, int offset) {
        try {
            return field.modelToView2D(offset);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static <T extends Component> T findByName(Container root, String name, Class<T> type) {
        for (Component component : root.getComponents()) {
            if (type.isInstance(component) && name.equals(component.getName())) {
                return type.cast(component);
            }
            if (component instanceof Container container) {
                T found = findByName(container, name, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void onEdt(Runnable runnable) throws Exception {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                runnable.run();
            } catch (Throwable t) {
                failure.set(t);
            }
        });
        if (failure.get() instanceof AssertionError assertionError) {
            throw assertionError;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
    }

    private static final class RecordingHandler implements VariableQuickEditHandler {
        private final Map<String, String> groupVariables;
        private final List<String> updates = new ArrayList<>();
        private final List<String> creates = new ArrayList<>();
        private final List<String> openedManagers = new ArrayList<>();

        private RecordingHandler(Map<String, String> groupVariables) {
            this.groupVariables = groupVariables;
        }

        @Override
        public boolean update(String name, VariableType type, String value) {
            updates.add(name + "|" + type + "|" + value);
            groupVariables.put(name, value);
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            return true;
        }

        @Override
        public boolean create(String name, VariableType type, String value) {
            creates.add(name + "|" + type + "|" + value);
            groupVariables.put(name, value);
            RequestExecutionContext.setCurrentScope(RequestExecutionScope.fromGroupVariables(groupVariables));
            return true;
        }

        @Override
        public String scopeName(String name, VariableType type) {
            return type == VariableType.GROUP ? "Users" : null;
        }

        @Override
        public boolean canOpenManager(VariableType type) {
            return true;
        }

        @Override
        public void openManager(String name, VariableType type) {
            openedManagers.add(name + "|" + type);
        }

        @Override
        public List<CreateTarget> createTargets() {
            return List.of(new CreateTarget(VariableType.GROUP, "Group"));
        }
    }
}
