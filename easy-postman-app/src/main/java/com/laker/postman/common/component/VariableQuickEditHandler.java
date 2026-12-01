package com.laker.postman.common.component;

import com.laker.postman.variable.VariableType;

import java.util.List;

/**
 * 变量悬浮弹窗的编辑能力。
 * <p>
 * 通用组件只负责交互，具体写到哪个环境/分组以及如何持久化、刷新界面由宿主面板层实现。
 */
public interface VariableQuickEditHandler {

    /**
     * 更新已定义变量当前生效的那一条。
     */
    boolean update(String name, VariableType type, String value);

    /**
     * 在指定作用域新建变量。
     */
    boolean create(String name, VariableType type, String value);

    /**
     * 当前可新建变量的作用域，按推荐顺序排列。
     */
    List<CreateTarget> createTargets();

    /**
     * 变量当前生效所在的具体作用域名称（如环境名、分组名），未知时返回 null。
     */
    default String scopeName(String name, VariableType type) {
        return null;
    }

    default boolean canOpenManager(VariableType type) {
        return false;
    }

    /**
     * 打开对应作用域的变量管理界面。
     */
    default void openManager(String name, VariableType type) {
    }

    record CreateTarget(VariableType type, String label) {
        @Override
        public String toString() {
            return label;
        }
    }
}
