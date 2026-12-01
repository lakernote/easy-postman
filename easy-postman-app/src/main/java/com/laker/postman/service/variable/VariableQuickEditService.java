package com.laker.postman.service.variable;

import com.laker.postman.collection.model.RequestGroup;
import com.laker.postman.model.Environment;
import com.laker.postman.model.Variable;
import com.laker.postman.util.MessageKeys;
import com.laker.postman.variable.VariableType;
import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.List;

/**
 * 悬浮弹窗快速编辑变量的模型操作。
 * <p>
 * 只修改内存模型，不负责持久化和界面刷新；查找规则与变量解析保持一致，确保改到的正是当前生效的那一条。
 */
@UtilityClass
public class VariableQuickEditService {

    public boolean isEditable(VariableType type) {
        return type == VariableType.ENVIRONMENT
                || type == VariableType.GLOBAL
                || type == VariableType.GROUP;
    }

    /**
     * 不可编辑类型的原因说明 key；可编辑类型返回 null。
     */
    public String readOnlyReasonKey(VariableType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case VARIABLE -> MessageKeys.VARIABLE_HOVER_READONLY_RUNTIME;
            case ITERATION_DATA -> MessageKeys.VARIABLE_HOVER_READONLY_ITERATION_DATA;
            case BUILT_IN -> MessageKeys.VARIABLE_HOVER_READONLY_BUILT_IN;
            default -> null;
        };
    }

    /**
     * 更新环境中第一条已启用的同名变量（与 {@link Environment#get(String)} 的解析规则一致）。
     */
    public boolean updateEnvironmentVariable(Environment environment, String key, String value) {
        if (environment == null || isBlank(key) || environment.getVariableList() == null) {
            return false;
        }
        for (Variable variable : environment.getVariableList()) {
            if (variable != null && variable.isEnabled() && key.equals(variable.getKey())) {
                variable.setValue(value);
                return true;
            }
        }
        return false;
    }

    /**
     * 在环境中新增变量；已存在同名变量时更新并启用第一条。
     */
    public boolean addEnvironmentVariable(Environment environment, String key, String value) {
        if (environment == null || isBlank(key)) {
            return false;
        }
        if (environment.getVariableList() == null) {
            environment.setVariableList(new ArrayList<>());
        }
        if (updateEnvironmentVariable(environment, key, value)) {
            return true;
        }
        for (Variable variable : environment.getVariableList()) {
            if (variable != null && key.equals(variable.getKey())) {
                variable.setValue(value);
                variable.setEnabled(true);
                return true;
            }
        }
        environment.getVariableList().add(new Variable(true, key, value));
        return true;
    }

    /**
     * 找到当前生效的分组变量所属分组：分组链从外到内，内层覆盖外层，禁用的变量不生效。
     */
    public RequestGroup findOwningGroup(List<RequestGroup> groupChain, String key) {
        if (groupChain == null || isBlank(key)) {
            return null;
        }
        for (int i = groupChain.size() - 1; i >= 0; i--) {
            RequestGroup group = groupChain.get(i);
            if (findGroupVariable(group, key, true) != null) {
                return group;
            }
        }
        return null;
    }

    public RequestGroup updateGroupVariable(List<RequestGroup> groupChain, String key, String value) {
        RequestGroup owner = findOwningGroup(groupChain, key);
        if (owner == null) {
            return null;
        }
        Variable variable = findGroupVariable(owner, key, true);
        if (variable == null) {
            return null;
        }
        variable.setValue(value);
        return owner;
    }

    /**
     * 新增到请求所在的最内层分组；返回被修改的分组。
     */
    public RequestGroup addGroupVariable(List<RequestGroup> groupChain, String key, String value) {
        RequestGroup target = innermostGroup(groupChain);
        if (target == null || isBlank(key)) {
            return null;
        }
        Variable existing = findGroupVariable(target, key, false);
        if (existing != null) {
            existing.setValue(value);
            existing.setEnabled(true);
            return target;
        }
        List<Variable> variables = target.getVariables() == null
                ? new ArrayList<>()
                : new ArrayList<>(target.getVariables());
        variables.add(new Variable(true, key, value));
        target.setVariables(variables);
        return target;
    }

    public RequestGroup innermostGroup(List<RequestGroup> groupChain) {
        if (groupChain == null || groupChain.isEmpty()) {
            return null;
        }
        return groupChain.get(groupChain.size() - 1);
    }

    private Variable findGroupVariable(RequestGroup group, String key, boolean enabledOnly) {
        if (group == null || group.getVariables() == null) {
            return null;
        }
        Variable found = null;
        for (Variable variable : group.getVariables()) {
            if (variable != null && (!enabledOnly || variable.isEnabled()) && key.equals(variable.getKey())) {
                // 与 CollectionInheritance.mergeEnabledGroupVariables 一致：同一分组内后出现的同名变量生效
                found = variable;
            }
        }
        return found;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
