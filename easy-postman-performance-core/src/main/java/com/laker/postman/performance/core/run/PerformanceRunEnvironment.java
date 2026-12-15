package com.laker.postman.performance.core.run;

import com.laker.postman.model.EnvironmentProxySettings;
import lombok.Value;

import java.util.List;

@Value
public class PerformanceRunEnvironment {
    String id;
    String name;
    List<PerformanceRunVariable> variables;
    /**
     * 环境级代理覆盖快照；为空表示跟随执行端全局代理。
     */
    EnvironmentProxySettings proxy;

    public PerformanceRunEnvironment(String id, String name, List<PerformanceRunVariable> variables) {
        this(id, name, variables, null);
    }

    public PerformanceRunEnvironment(String id,
                                     String name,
                                     List<PerformanceRunVariable> variables,
                                     EnvironmentProxySettings proxy) {
        this.id = id;
        this.name = name;
        this.variables = PerformanceRunVariableSet.copyVariables(variables);
        this.proxy = proxy == null ? null : proxy.copy();
    }

    public static PerformanceRunEnvironment empty() {
        return new PerformanceRunEnvironment(null, null, List.of());
    }
}
