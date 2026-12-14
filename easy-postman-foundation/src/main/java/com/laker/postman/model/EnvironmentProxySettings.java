package com.laker.postman.model;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@NoArgsConstructor
public class EnvironmentProxySettings implements Serializable {
    private static final long serialVersionUID = 1L;

    private Boolean enabled;
    private String mode = "MANUAL";
    private String type = "HTTP";
    private String host = "";
    private String port = "";
    private String username = "";
    private String password = "";
    private boolean sslVerificationDisabled;

    public EnvironmentProxySettings(EnvironmentProxySettings source) {
        if (source == null) {
            return;
        }
        enabled = source.enabled;
        mode = source.mode;
        type = source.type;
        host = source.host;
        port = source.port;
        username = source.username;
        password = source.password;
        sslVerificationDisabled = source.sslVerificationDisabled;
    }
}
