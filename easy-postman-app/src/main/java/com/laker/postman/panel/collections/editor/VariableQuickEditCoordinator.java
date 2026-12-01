package com.laker.postman.panel.collections.editor;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.common.UiSingletonFactory;
import com.laker.postman.common.component.VariableQuickEditHandler;
import com.laker.postman.model.Environment;
import com.laker.postman.panel.env.EnvironmentPanel;
import com.laker.postman.panel.sidebar.SidebarTab;
import com.laker.postman.panel.sidebar.SidebarTabPanel;
import com.laker.postman.service.EnvironmentService;
import com.laker.postman.service.GlobalVariablesService;
import com.laker.postman.service.collections.ActiveCollectionRequestRepository;
import com.laker.postman.service.collections.CollectionRequestRepository;
import com.laker.postman.service.variable.VariableQuickEditService;
import com.laker.postman.variable.VariableType;
import lombok.extern.slf4j.Slf4j;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.util.ArrayList;
import java.util.List;

/**
 * 变量悬浮弹窗的宿主实现：把修改写回当前生效的环境 / 全局 / 分组，并持久化、刷新相关面板。
 */
@Slf4j
final class VariableQuickEditCoordinator implements VariableQuickEditHandler {

    private final RequestEditorPanel editorPanel;
    private final CollectionRequestRepository requestRepository;
    private final CollectionTreeEditorGateway collectionGateway;

    VariableQuickEditCoordinator(RequestEditorPanel editorPanel) {
        this(editorPanel, new ActiveCollectionRequestRepository(), new CollectionTreeEditorGateway());
    }

    VariableQuickEditCoordinator(RequestEditorPanel editorPanel,
                                 CollectionRequestRepository requestRepository,
                                 CollectionTreeEditorGateway collectionGateway) {
        this.editorPanel = editorPanel;
        this.requestRepository = requestRepository;
        this.collectionGateway = collectionGateway;
    }

    @Override
    public boolean update(String name, VariableType type, String value) {
        if (type == null) {
            return false;
        }
        return switch (type) {
            case ENVIRONMENT -> mutateEnvironment(env -> VariableQuickEditService.updateEnvironmentVariable(env, name, value));
            case GLOBAL -> mutateGlobals(globals -> VariableQuickEditService.updateEnvironmentVariable(globals, name, value));
            case GROUP -> persistGroup(VariableQuickEditService.updateGroupVariable(currentGroupChain(), name, value));
            default -> false;
        };
    }

    @Override
    public boolean create(String name, VariableType type, String value) {
        if (type == null) {
            return false;
        }
        return switch (type) {
            case ENVIRONMENT -> mutateEnvironment(env -> VariableQuickEditService.addEnvironmentVariable(env, name, value));
            case GLOBAL -> mutateGlobals(globals -> VariableQuickEditService.addEnvironmentVariable(globals, name, value));
            case GROUP -> persistGroup(VariableQuickEditService.addGroupVariable(currentGroupChain(), name, value));
            default -> false;
        };
    }

    @Override
    public List<CreateTarget> createTargets() {
        List<CreateTarget> targets = new ArrayList<>();
        Environment activeEnvironment = EnvironmentService.getActiveEnvironment();
        if (activeEnvironment != null) {
            targets.add(new CreateTarget(VariableType.ENVIRONMENT,
                    withScopeName(VariableType.ENVIRONMENT, activeEnvironment.getName())));
        }
        RequestGroup group = VariableQuickEditService.innermostGroup(currentGroupChain());
        if (group != null) {
            targets.add(new CreateTarget(VariableType.GROUP, withScopeName(VariableType.GROUP, group.getName())));
        }
        targets.add(new CreateTarget(VariableType.GLOBAL, VariableType.GLOBAL.getDisplayName()));
        return targets;
    }

    @Override
    public String scopeName(String name, VariableType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case ENVIRONMENT -> {
                Environment environment = EnvironmentService.getActiveEnvironment();
                yield environment == null ? null : environment.getName();
            }
            case GROUP -> {
                RequestGroup group = VariableQuickEditService.findOwningGroup(currentGroupChain(), name);
                yield group == null ? null : group.getName();
            }
            default -> null;
        };
    }

    @Override
    public boolean canOpenManager(VariableType type) {
        return VariableQuickEditService.isEditable(type);
    }

    @Override
    public void openManager(String name, VariableType type) {
        if (type == null) {
            return;
        }
        switch (type) {
            case ENVIRONMENT -> openEnvironmentManager(name);
            case GLOBAL -> UiSingletonFactory.getInstance(SidebarTabPanel.class).openGlobalVariable(name);
            case GROUP -> openGroupManager(name);
            default -> {
                // 只读类型没有管理入口
            }
        }
    }

    private void openEnvironmentManager(String name) {
        Environment environment = EnvironmentService.getActiveEnvironment();
        if (environment == null
                || !UiSingletonFactory.getInstance(SidebarTabPanel.class).showTab(SidebarTab.ENVIRONMENTS)) {
            return;
        }
        // 切换侧边栏后环境面板可能刚完成初始化，延后一拍再定位
        SwingUtilities.invokeLater(() -> UiSingletonFactory.getInstance(EnvironmentPanel.class)
                .focusVariable(environment, name));
    }

    private void openGroupManager(String name) {
        RequestGroup group = VariableQuickEditService.findOwningGroup(currentGroupChain(), name);
        DefaultMutableTreeNode groupNode = collectionGateway.findGroupNode(group);
        editorPanel.openGroupVariables(group, groupNode);
    }

    private boolean mutateEnvironment(MutationPredicate<Environment> mutation) {
        Environment environment = EnvironmentService.getActiveEnvironment();
        if (environment == null || !mutation.apply(environment)) {
            return false;
        }
        EnvironmentService.saveEnvironment(environment);
        UiSingletonFactory.getExistingInstance(EnvironmentPanel.class)
                .ifPresent(panel -> panel.reloadEnvironmentIfShowing(environment));
        return true;
    }

    private boolean mutateGlobals(MutationPredicate<Environment> mutation) {
        GlobalVariablesService service = GlobalVariablesService.getInstance();
        if (!mutation.apply(service.getGlobalVariables())) {
            return false;
        }
        service.saveGlobalVariables();
        UiSingletonFactory.getExistingInstance(SidebarTabPanel.class)
                .ifPresent(SidebarTabPanel::reloadGlobalVariablesIfShowing);
        return true;
    }

    private boolean persistGroup(RequestGroup group) {
        if (group == null) {
            return false;
        }
        collectionGateway.saveCurrentTree();
        editorPanel.refreshSelectedRequestExecutionScope();
        editorPanel.reloadOpenGroupVariables(group);
        return true;
    }

    private List<RequestGroup> currentGroupChain() {
        String requestId = editorPanel.selectedNormalRequestId();
        if (requestId == null || requestId.isBlank()) {
            return List.of();
        }
        return requestRepository.findRequestContextById(requestId)
                .map(context -> context.getGroupChain())
                .orElse(List.of());
    }

    private static String withScopeName(VariableType type, String scopeName) {
        if (scopeName == null || scopeName.isBlank()) {
            return type.getDisplayName();
        }
        return type.getDisplayName() + " · " + scopeName;
    }

    @FunctionalInterface
    private interface MutationPredicate<T> {
        boolean apply(T target);
    }
}
