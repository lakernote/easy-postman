---
name: create-verification-skill
description: Create or update a repository-local verification Skill that exercises an EasyPostman Swing, CLI, or runtime feature through its real entry point and captures observable evidence.
---

# Create a Verification Skill

1. Trace the requested feature from its real entry point to the outcome the user cares about. Find its launch command, required setup, existing TestNG tests or fixtures, and any file or runtime side effect worth checking. Use the [Swing and Maven recipes](references/swing-maven.md) for this repository.
2. Create or update a scoped `.agents/skills/verify-<area>/SKILL.md`. Give it a narrow trigger and real commands covering launch, readiness, how to exercise the feature, evidence and cleanup. Reuse an existing driver or test seam. Add a feature map under `references/` when multiple journeys need separate instructions.
3. For each journey, record how the user reaches it, the action and inputs, what proves success, and any relevant failure, Cancel, restart or compatibility path. Check persisted data or actual runtime behavior when the feature changes it. Keep fixtures and evidence free of sensitive user data.
4. Run at least one documented journey in isolation when the required runtime is available. Check that the expected evidence was produced, then stop the process you started. State which parts ran and what still needs a desktop, a plugin or another prerequisite. A component test can establish component behavior. Native focus, painting and window interaction need a display.

Inspired by [Lauren Tan's create-verification-skill](https://github.com/cursor/plugins/blob/main/pstack/skills/create-verification-skill/SKILL.md).
