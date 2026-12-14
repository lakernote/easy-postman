package com.laker.postman.performance.core.run;

import lombok.Value;

@Value
public class PerformanceRunProxySettings {
    Boolean enabled;
    String mode;
    String type;
    String host;
    String port;
    String username;
    String password;
    boolean sslVerificationDisabled;
}
