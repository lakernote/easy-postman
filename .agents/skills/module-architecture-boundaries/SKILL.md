---
name: module-architecture-boundaries
description: Decide EasyPostman Maven module ownership and check dependency direction, shared resources, or plugin compatibility when changing an architectural boundary.
---

# Module Architecture Boundaries

Read the relevant sections of [the module guide](../../../docs/ARCHITECTURE_MODULES_zh.md) and [AGENTS.md](../../../AGENTS.md). Check the owning module's `pom.xml`, actual callers, and resource lookup before moving code or adding a dependency.

- For shared functionality, identify the owner by responsibility and dependencies. Keep host composition and Swing adapters outside headless modules. For request work, distinguish headless specifications and URL helpers, app-side preparation, HTTP runtime execution, and UI adapters.
- For shared UI, check message keys and icon ownership before adding resources. Use foundation common message keys for generic labels and each module's bundle for its own messages. Generic action icons belong in UI. App and plugin domain icons belong with their owners.
- For updates, keep discovery and release selection in platform and concrete download, installer, and dialog behavior in app. Pass app settings through `UpdateSettingsProvider`.
- For generic SVG actions and sidebar icons, start with the Lucide conventions in the project README. Existing monochrome themeable assets use `viewBox="0 0 24 24"`, `fill="none"`, `stroke="currentColor"`, a `2`-unit stroke, and rounded caps and joins. Use `IconUtil.createThemed(...)` for neutral icons. Use the fixed on-primary color on brand buttons.
- Prefer an existing public or package-level seam or an architecture test. Introduce a production abstraction only when the production design benefits from it.

## Plugin Compatibility

Check what an already-built plugin can link to before removing or changing a public type, member, resource path, or contract. Platform modules consumed with `provided` scope, including plugin API, foundation, and UI, are part of this check. For a compatible move, keep the old entry point or a binary-compatible facade.

For an intentional break, bump the root `plugin.platform.version` and set the official plugins' `plugin.minPlatformVersion` and `plugin.maxPlatformVersion` accordingly. Set version and minimum app version for plugins rebuilt for the release as needed. Verify the loader or update check rejects the old range before loading. Existing published catalog records describe specific JAR hashes. Follow the [plugin release workflow](../../../.github/workflows/plugin-release.yml) for rebuilt artifacts and the [catalog rules in AGENTS.md](../../../AGENTS.md#plugin-system-summary) if a manual catalog edit is required.

## Verification

Run `ModuleArchitectureBoundaryTest` in `easy-postman-app` for boundary changes. For plugin changes, choose `PluginRuntimeTest` in `easy-postman-plugin-runtime` and/or `PluginUpdateCheckerTest` in app based on the affected path. For platform update selection, use the relevant test among `UpdateSourceSelectorTest`, `PlatformDownloadUrlResolverTest`, and `AppReleaseSelectorTest` in `easy-postman-platform`. Use the [targeted Maven pattern](../diagnosing-bugs/SKILL.md#targeted-maven-checks) with the matching module.
