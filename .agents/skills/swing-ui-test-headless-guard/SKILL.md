---
name: swing-ui-test-headless-guard
description: Add or update Swing TestNG tests in EasyPostman and decide whether they require a display or can run headlessly on the EDT.
---

# Swing UI Test Headless Guard

- Extend [AbstractSwingUiTest](../../../easy-postman-app/src/test/java/com/laker/postman/test/AbstractSwingUiTest.java) for display-dependent app tests. It skips when AWT is headless or Linux has neither `DISPLAY` nor `WAYLAND_DISPLAY`. Reuse this guard and keep non-display tests runnable in CI.
- Create, interact with, and dispose Swing components on the EDT. Follow the nearest existing test. Keep cleanup reliable if an assertion fails.
- Use the [targeted Maven pattern](../diagnosing-bugs/SKILL.md#targeted-maven-checks). With `-Djava.awt.headless=true`, confirm the expected skip in Surefire. Run the selected test without that flag on a desktop to check GUI behavior.
