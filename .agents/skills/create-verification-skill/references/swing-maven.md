# EasyPostman Swing and Maven Verification

## Pick the entry point

- For headless behavior, use a focused TestNG class in its owning Maven module or a checked-in CLI fixture such as [collection-cli](../../../../docs/examples/collection-cli). To verify an HTTP journey locally, copy the fixture to temporary storage and point it at a loopback endpoint you control. See [diagnosing-bugs](../../diagnosing-bugs/SKILL.md) for the focused Maven command. Surefire sets `user.home` to the module's `target/test-home`.
- For a Swing component, reuse the existing EDT pattern and assert the component state or resulting action. Use the [Swing headless guard](../../swing-ui-test-headless-guard/SKILL.md) for tests that require a display.
- For an end-to-end Swing journey, launch the current app with a fresh state directory. Use native desktop controls when available and select controls by visible label or accessible name. A rendered window plus completion of the target action proves more than a startup log alone.

## Launch an isolated desktop build

Run the build from the repo root and use the exact artifact for that build. Old versioned JARs may still exist in `target`.

```bash
mvn -pl easy-postman-app -am -DskipTests package &&
app_version=$(mvn -q -pl easy-postman-app help:evaluate -Dexpression=project.version -DforceStdout -Dstyle.color=never) &&
app_jar="easy-postman-app/target/easy-postman-${app_version}.jar" &&
test -f "$app_jar" &&
verify_root=$(mktemp -d) &&
java -Duser.home="$verify_root" -DeasyPostman.portable=false -jar "$app_jar"
```

Run the launch on a desktop without `java.awt.headless=true`. Keep the JVM alive while driving the app. For normal mode, data and logs live under `$verify_root/EasyPostman`, and the single-instance lock is scoped to that data root. If the journey specifically requires portable mode, use `-DeasyPostman.portable=true -DeasyPostman.app.dir="$verify_root" -DeasyPostman.data.dir="$verify_root/data"` before `-jar` so state and logs both stay temporary. `GUI main content ready` in the log helps identify startup completion. Confirm the target view responds before proceeding.

## Example evidence for environment persistence

Open Environments in a disposable workspace and edit a fixture variable. For autosave, commit the cell edit and wait for the value in the active workspace's `environments.json` before clicking Save. If explicit Save is in scope, exercise it as a separate journey. Close and restart the same isolated app with the existing `verify_root`, then confirm the value in the UI. If the change affects variable substitution, send a request to a local test endpoint and check the received value. Save the redacted evidence needed to show the result. Close the instance you started before removing its disposable data.
