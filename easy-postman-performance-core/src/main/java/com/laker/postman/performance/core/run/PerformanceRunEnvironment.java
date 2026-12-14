package com.laker.postman.performance.core.run;

import lombok.Value;

import java.util.List;

@Value
public class PerformanceRunEnvironment {
    String id;
    String name;
    List<PerformanceRunVariable> variables;
    PerformanceRunProxySettings proxySettings;

    public PerformanceRunEnvironment(String id, String name, List<PerformanceRunVariable> variables) {
        this(id, name, variables, null);
    }

    public PerformanceRunEnvironment(String id,
                                     String name,
                                     List<PerformanceRunVariable> variables,
                                     PerformanceRunProxySettings proxySettings) {
        this.id = id;
        this.name = name;
        this.variables = PerformanceRunVariableSet.copyVariables(variables);
        this.proxySettings = proxySettings;
    }

    public static PerformanceRunEnvironment empty() {
        return new PerformanceRunEnvironment(null, null, List.of());
    }
}
