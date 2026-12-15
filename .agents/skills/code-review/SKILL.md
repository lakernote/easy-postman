---
name: code-review
description: Review EasyPostman changes since a commit, branch, or merge base on two separate axes, repository standards and the originating spec or issue. Use when asked to review a branch, PR, or work-in-progress changes.
---

# Code Review

1. Pin the base. Use the ref the user gave, or ask. Confirm `git rev-parse <base>` resolves and the diff is non-empty. Collect `git diff --merge-base <base>`, untracked files from `git ls-files --others --exclude-standard`, and `git log <base>..HEAD --oneline`.
2. Find the spec: issue references in commits or the PR body via `gh`, a path the user named, or a matching doc under `docs/`. With no spec, review standards only and say so.
3. Find the standards: [AGENTS.md](../../../AGENTS.md), [the module guide](../../../docs/ARCHITECTURE_MODULES_zh.md), [CONTRIBUTING](../../../.github/CONTRIBUTING.md), and every skill in `.agents/skills/` whose description matches the touched area.
4. Review both axes independently, in parallel subagents with fresh context when available. Give each the diff commands and its own sources only.
   - **Standards**: cite the rule (file and line) for each violation. Also flag judgement-call smells from the baseline below. A documented repository rule overrides the baseline. Skip what an existing test or build already enforces, such as `ModuleArchitectureBoundaryTest`, `HostComponentsTest`, `I18nGovernanceTest`, or the `*ConventionsTest` classes, and instead run the relevant ones.
   - **Spec**: list missing or partial requirements, unrequested behavior, and requirements implemented incorrectly. Quote the spec line for each.
5. Report under `## Standards` and `## Spec` without merging or reranking across axes. End with the count per axis and the worst finding in each. Optionally hand the riskiest change to [blast-radius](../blast-radius/SKILL.md).

## Repository checks worth naming

Module ownership and dependency direction, Swing access from headless modules, `new` on a `UiSingletonPanel`, missing `HostComponents` registration, hard-coded UI strings or duplicated common keys, fixed font sizes, duplicate icon paths, EDT violations, Spring annotations instead of the custom IOC, and public API changes that affect built plugins.

## Smell baseline

Mysterious Name, Duplicated Code, Feature Envy, Data Clumps, Primitive Obsession, Repeated Switches, Shotgun Surgery, Divergent Change, Speculative Generality, Message Chains, Middle Man, and Refused Bequest, as defined in Fowler's _Refactoring_. Label each as "possible <smell>", quote the hunk, and suggest the fix.

Inspired by [Matt Pocock's code-review](https://github.com/mattpocock/skills/blob/main/skills/engineering/code-review/SKILL.md).
