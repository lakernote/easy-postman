---
name: maintaining-agent-skills
description: Create, edit, or prune EasyPostman repository skills and the skill list in AGENTS.md, including capturing durable learnings from a session. Use when changing files under .agents/skills or when the user asks to reflect on a session.
---

# Maintaining Agent Skills

`.agents/skills/<name>/SKILL.md` is the single source. The [contribution guide](../../../.github/CONTRIBUTING.md#claude-code-setup) documents the optional local bridge for Claude Code. `AgentSkillsConventionsTest` in `easy-postman-app` checks the layout.

1. Decide whether the knowledge belongs in a skill. Keep repository-specific judgement that code, tests, or docs do not already make obvious. Prefer a guard test via [correct-repeated-mistakes](../correct-repeated-mistakes/SKILL.md) for anything checkable. Link to the owning doc or class instead of copying it.
2. Write the frontmatter. Set `name` to the lowercase kebab-case directory name and use terms people recognize when asking for the workflow. Keep `description` to one or two sentences naming the purpose and distinct triggers. The full `SKILL.md` loads when selected. Codex CLI's initial list defaults to names and paths. Mention the Skill explicitly when the match depends on its description. See [Codex CLI skill descriptions](https://developers.openai.com/codex/skills#skill-descriptions-in-codex-cli).
3. Write the body as ordered steps that each end in an observable completion state, followed by on-demand reference. Prefer positive instructions. Move material that only some uses need into `references/`. Use relative links and real class, test, and file names.
4. Add or update the entry in the [AGENTS.md skill list](../../../AGENTS.md#available-skills). Credit an adapted external skill with an "Inspired by" link.
5. Run `AgentSkillsConventionsTest` with the [targeted Maven pattern](../diagnosing-bugs/SKILL.md#targeted-maven-checks).

## Reflecting on a session

Read the conversation for user corrections, commands or quirks discovered the hard way, context the agent could have fetched itself, skipped checks, and skills that should have triggered. Keep a finding only if it will hold for months and changes what a future agent does. Drop one-offs and details that drift, such as SHAs, versions, and counts. Route each finding to an existing skill edit, a description tweak, or a guard-test backlog item. Present accepted, rejected, and backlog findings and wait for approval before editing.

Inspired by [Matt Pocock's writing-for-agents](https://github.com/mattpocock/skills/blob/main/skills/productivity/writing-for-agents/SKILL.md) and [Lauren Tan's reflect](https://github.com/cursor/plugins/blob/main/pstack/skills/reflect/SKILL.md).
