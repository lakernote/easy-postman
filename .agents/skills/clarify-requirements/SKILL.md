---
name: clarify-requirements
description: Clarify ambiguous EasyPostman feature requests or design decisions before implementation by reading the repository, testing domain terms against real workflows, and capturing agreed behavior.
---

# Clarify Requirements

1. Restate the requested outcome and trace the current user entry point, owning module, persisted data and closest tests as applicable. Read [AGENTS.md](../../../AGENTS.md) and the relevant section of the [module guide](../../../docs/ARCHITECTURE_MODULES_zh.md). Consult the [workspace files](../../../docs/WORKSPACE_FILES_zh.md) or [plugin runtime guide](../../../docs/PLUGIN_RUNTIME_ARCHITECTURE_zh.md) when the change reaches those boundaries.
2. Answer questions that source, tests or docs can settle. Cite the evidence. If an important choice remains, ask one decision at a time with a recommended default and the observable consequence. Continue with independent work while a decision is pending. Proceed with a stated assumption for reversible details.
3. Check the wording against a concrete user journey. Pin down terms that affect behavior, such as saved versus open requests, workspace versus environment settings, or inherited versus explicit values. For Swing flows, identify where the user starts, what commits the change, and what Save, Cancel or reopen does. Consider older saved data or plugin callers when the change touches their contracts.
4. Capture the agreed behavior, material decisions, and the smallest check that would prove each affected outcome. Update the relevant existing docs or decision record when documentation is part of the task. Reuse established repository terminology and document locations.

Inspired by [Matt Pocock's grill-with-docs](https://github.com/mattpocock/skills/blob/main/skills/engineering/grill-with-docs/SKILL.md).
