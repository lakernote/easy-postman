package com.laker.postman.http.runtime.app;

import com.laker.postman.http.runtime.config.ProxyConfig;
import com.laker.postman.model.Environment;
import com.laker.postman.model.EnvironmentProxySettings;
import com.laker.postman.service.GlobalVariablesService;
import com.laker.postman.util.I18nUtil;
import com.laker.postman.util.MessageKeys;
import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves the environment-level proxy override into concrete runtime values.
 */
@UtilityClass
public class EnvironmentProxyResolver {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([^{}]+?)\\s*}}");

    /**
     * Concrete proxy values for one environment. {@code null} fields mean "use the global value";
     * a non-null {@code error} means the override is unusable and proxied requests must fail.
     */
    public record ResolvedProxy(
            String mode,
            boolean enabled,
            String proxyMode,
            String type,
            String host,
            int port,
            String username,
            String password,
            Boolean sslVerificationDisabled,
            String error
    ) {
        public boolean overridesGlobal() {
            return !EnvironmentProxySettings.MODE_INHERIT.equals(mode);
        }
    }

    public static ResolvedProxy resolve(Environment environment) {
        EnvironmentProxySettings settings = environment == null ? null : environment.getProxy();
        String mode = EnvironmentProxySettings.resolveMode(settings);
        return switch (mode) {
            case EnvironmentProxySettings.MODE_DISABLED -> new ResolvedProxy(
                    mode, false, null, null, null, 0, null, null, null, null);
            case EnvironmentProxySettings.MODE_MANUAL -> resolveManual(environment, settings);
            case EnvironmentProxySettings.MODE_SYSTEM -> resolveSystem(environment, settings);
            default -> new ResolvedProxy(mode, false, null, null, null, 0, null, null, null, null);
        };
    }

    private static ResolvedProxy resolveManual(Environment environment, EnvironmentProxySettings settings) {
        List<String> problems = new ArrayList<>();
        String host = resolveVariables(environment, settings.getHost()).trim();
        String portText = resolveVariables(environment, settings.getPort()).trim();
        String username = resolveVariables(environment, settings.getUsername()).trim();

        if (!collectUnresolved(problems, MessageKeys.SETTINGS_PROXY_HOST, host) && host.isEmpty()) {
            problems.add(I18nUtil.getMessage(MessageKeys.ENV_PROXY_ERROR_HOST_EMPTY));
        }
        int port = ProxyConfig.parsePort(portText);
        if (!collectUnresolved(problems, MessageKeys.SETTINGS_PROXY_PORT, portText) && port == 0) {
            problems.add(I18nUtil.getMessage(MessageKeys.ENV_PROXY_ERROR_PORT_INVALID, portText));
        }
        collectUnresolved(problems, MessageKeys.SETTINGS_PROXY_USERNAME, username);

        return new ResolvedProxy(
                EnvironmentProxySettings.MODE_MANUAL,
                true,
                EnvironmentProxySettings.MODE_MANUAL,
                EnvironmentProxySettings.normalizeType(settings.getType()),
                containsUnresolvedPlaceholder(host) ? "" : host,
                port,
                containsUnresolvedPlaceholder(username) ? "" : username,
                resolveLenient(environment, settings.getPassword()),
                settings.isSslVerificationDisabled(),
                toError(environment, problems)
        );
    }

    private static ResolvedProxy resolveSystem(Environment environment, EnvironmentProxySettings settings) {
        List<String> problems = new ArrayList<>();
        String username = resolveVariables(environment, settings.getUsername()).trim();
        collectUnresolved(problems, MessageKeys.SETTINGS_PROXY_USERNAME, username);
        return new ResolvedProxy(
                EnvironmentProxySettings.MODE_SYSTEM,
                true,
                EnvironmentProxySettings.MODE_SYSTEM,
                EnvironmentProxySettings.TYPE_HTTP,
                "",
                0,
                containsUnresolvedPlaceholder(username) ? "" : username,
                resolveLenient(environment, settings.getPassword()),
                settings.isSslVerificationDisabled(),
                toError(environment, problems)
        );
    }

    private static boolean collectUnresolved(List<String> problems, String fieldLabelKey, String resolvedValue) {
        Matcher matcher = PLACEHOLDER.matcher(resolvedValue == null ? "" : resolvedValue);
        if (!matcher.find()) {
            return false;
        }
        problems.add(I18nUtil.getMessage(MessageKeys.ENV_PROXY_ERROR_UNRESOLVED,
                fieldLabel(fieldLabelKey), matcher.group()));
        return true;
    }

    private static String fieldLabel(String labelKey) {
        return I18nUtil.getMessage(labelKey).replaceAll("[:：]\\s*$", "").trim();
    }

    private static String toError(Environment environment, List<String> problems) {
        if (problems.isEmpty()) {
            return null;
        }
        String name = environment == null || environment.getName() == null ? "" : environment.getName();
        return I18nUtil.getMessage(MessageKeys.ENV_PROXY_ERROR_INVALID, name, String.join("; ", problems));
    }

    /**
     * Resolves {@code {{name}}} from the environment first, then from global variables.
     */
    public static String resolveVariables(Environment environment, String value) {
        if (value == null || value.isEmpty() || !value.contains("{{")) {
            return value == null ? "" : value;
        }
        Matcher matcher = PLACEHOLDER.matcher(value);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String resolved = lookupVariable(environment, matcher.group(1));
            matcher.appendReplacement(result, Matcher.quoteReplacement(resolved != null ? resolved : matcher.group()));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String lookupVariable(Environment environment, String name) {
        String value = environment == null ? null : environment.get(name);
        return value != null ? value : GlobalVariablesService.getInstance().get(name);
    }

    public static boolean containsUnresolvedPlaceholder(String value) {
        return value != null && PLACEHOLDER.matcher(value).find();
    }

    private static String resolveLenient(Environment environment, String value) {
        return resolveVariables(environment, value);
    }

}
