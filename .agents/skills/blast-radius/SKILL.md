---
name: blast-radius
description: Find what an EasyPostman change could break beyond its diff, such as built plugins, saved workspace files, CLI or MCP contracts, and resource lookups, and prove the key safety fact by running real code. Use for "what could this break", risky refactors, or a small diff you don't trust.
---

# Blast Radius

1. Read the change: the diff, the symbols and resources it adds, changes, or removes, and the behavior it now has that the diff does not spell out.
2. Find the one fact the change is safe because of, for example "no built plugin links to this member" or "old `collections.json` still loads". Spend most of the effort proving or disproving it.
3. Look where a caller search stops. In this repository check:
   - **Built plugins**: public types, members, and resource paths in the `provided` platform modules (plugin API, foundation, UI) and host-supplied libraries such as FlatLaf, MigLayout, RSyntaxTextArea, and Jackson. Check each official plugin's `pom.xml` for its provided set. Follow [plugin compatibility](../module-architecture-boundaries/SKILL.md#plugin-compatibility).
   - **Saved data**: Jackson field names, enum values, and defaults in [workspace files](../../../docs/WORKSPACE_FILES_zh.md), `easy_postman_settings.properties`, `user_settings.json`, and the performance `plan.json`. Older files must still load.
   - **External contracts**: collection, functional, performance, and mock CLI arguments and exit codes, MCP tool names and schemas in `McpToolSpecifications`, performance master and worker HTTP/JSON, the plugin descriptor, and the catalog format.
   - **Runtime wiring**: `HostComponents` registration, IOC injection order, script `pm.*` APIs and snippets, i18n keys across bundles, and icon paths.
   - **Threading**: EDT versus background work, startup ordering in `AppLauncher` and `StartupCoordinator`, and shutdown hooks.
4. Grade each risk honestly by likelihood and cost. Cite a real `file:line` or a search with no results. Keep confirmed risks separate from cleared ones.
5. Prove the safety fact by running it at the highest practical level: an existing or new focused TestNG test, `javap` against a previously built plugin JAR, loading an older fixture file, or a CLI or loopback run. Paste the command and result. Mark the fact unproven when you cannot run it.

## Report

- **What changed**, including the non-obvious part.
- **Safety fact**, with its proof or `unproven`.
- **Risks**: how each breaks, where, likelihood and cost, and the cheapest check.
- **Cleared**: what you checked and why it is fine.
- **Before merge**: the test or reproduction that would catch the real breakage.

Inspired by [Lauren Tan's blast-radius](https://github.com/cursor/plugins/blob/main/pstack/skills/blast-radius/SKILL.md).
