---
name: diagnosing-bugs
description: Diagnose a reproducible or intermittent EasyPostman defect, failing test, or performance regression by building a failure signal and checking the root cause through the affected Maven module or Swing path.
---

# Diagnosing Bugs

1. Record expected and observed behavior, revision, relevant inputs and exact reproduction steps. Use a disposable workspace or fixture when data may change. Redact credentials and sensitive request or response data from logs and evidence.
2. Find the shortest repeatable failure signal. Prefer an existing TestNG test at the owning module's public or package API, a CLI fixture, or a loopback HTTP fixture for transport behavior. For Swing symptoms, exercise the affected action on the EDT and wait for observable state or completion. Keep the real desktop path when focus, painting or window behavior is part of the defect. For intermittent failures, record repeat counts or capture a trace before changing code.
3. Minimize the input while preserving the symptom. Trace where the result first diverges. Try one falsifiable hypothesis or probe at a time, using targeted logs, a thread dump for a hang, or before/after timings when useful. Distinguish an observed cause from a plausible explanation when reproduction is incomplete.
4. Fix the cause at the owning boundary, remove temporary probes, and rerun the same failure signal. Keep a focused regression test when the existing suite misses the behavior and the check fits an existing seam. Run the nearby suite if the change affects adjacent behavior. Report the original failure, actual post-fix result, and any untested path.

## Targeted Maven checks

From the repository root, substitute the owning module and test class into this example.

```bash
mvn -q -pl easy-postman-app -am -Dtest=TestClass -Dsurefire.failIfNoSpecifiedTests=false -Djava.awt.headless=true test
```

For a display-dependent test, use the [Swing headless guard](../swing-ui-test-headless-guard/SKILL.md) and run on a desktop without the headless flag. Check the owning module's `target/surefire-reports` for the selected test and its executed or skipped count. Reactor success alone can occur when a class did not match or its test required a display.

Inspired by [Matt Pocock's diagnosing-bugs](https://github.com/mattpocock/skills/blob/main/skills/engineering/diagnosing-bugs/SKILL.md).
