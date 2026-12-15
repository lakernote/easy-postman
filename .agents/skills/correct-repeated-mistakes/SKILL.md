---
name: correct-repeated-mistakes
description: Turn a mistake that agents or contributors repeat in EasyPostman into a structural guard, preferring architecture, then types, then a failing test, and documentation last. Use after the user corrects the same kind of mistake twice or asks to make a class of mistake impossible.
---

# Correct Repeated Mistakes

Assume the next contributor sees only the files it opened, copies the nearest example, and takes the shortest path that compiles.

1. Collect evidence from the current correction, recent commits and reverts, review comments, and workarounds. Use two concrete occurrences to establish a recurring pattern. When the user directly asks to prevent a class of mistake, use the failure they describe as the starting case.
2. Fix each class at the highest level that works:
   1. **Architecture**: one owner per state, one supported way per task, internals that the wrong module cannot import, and one source of truth instead of hand-synced lists. Delete the legacy path an agent would copy.
   2. **Types**: make the bad state unrepresentable in the owning API.
   3. **Guard test**: extend the closest existing guard, such as `ModuleArchitectureBoundaryTest`, `ServiceLayerBoundaryTest`, `HostComponentsTest`, `I18nGovernanceTest`, `ToolWindowStyleConventionsTest`, or `SharedComponentThemeConventionsTest`. Make the failure message name the file, type, or method to use instead. When the pattern already exists widely, fail only on new occurrences with an explicit allowlist.
   4. **Docs or skill text**, only for judgement calls that cannot be checked. Update the owning skill or [AGENTS.md](../../../AGENTS.md) section.
3. Prove each new guard fails on a real past mistake, then passes on the fixed tree. Run it with the [targeted Maven pattern](../diagnosing-bugs/SKILL.md#targeted-maven-checks).
4. Remove rule text that a guard now enforces.

## Report

For each class: the evidence, the level chosen, why a higher level did not work, and the failing-then-passing guard run.

Inspired by [Lauren Tan's correct](https://github.com/cursor/plugins/blob/main/pstack/skills/correct/SKILL.md).
