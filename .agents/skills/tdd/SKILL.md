---
name: tdd
description: Implement known EasyPostman behavior test-first with focused TestNG tests. Use for requested TDD or red-green work, or to capture a concrete regression at an existing observable seam.
---

# Test-Driven Development

1. Name the behavior and the seam. A seam is the public or package API where the behavior is observable without reaching inside: a service method, a headless core module API, a CLI command over a [checked-in fixture](../../../docs/examples/collection-cli), a loopback HTTP endpoint for transport behavior, or a Swing component's state after an EDT action. For a non-trivial change, state the proposed seams with what each catches and misses before writing tests. Use the vocabulary of the owning module from [the module guide](../../../docs/ARCHITECTURE_MODULES_zh.md).
2. Go red. Write one focused test in the owning module next to its nearest existing test. Run it with the [targeted Maven pattern](../diagnosing-bugs/SKILL.md#targeted-maven-checks) and confirm it fails for the intended reason, not a compile error or missing display. Check `target/surefire-reports` for the selected test count.
3. Go green with the smallest production change at the owning boundary. Rerun the same test, then the nearby test class or module suite when adjacent behavior changes.
4. Repeat one vertical slice at a time: one seam, one test, one minimal implementation. Let each slice inform the next. Refactor after the behavior is green and covered.

## A test worth keeping

- Assert behavior through the seam. A refactor that keeps behavior should keep the test green.
- Take expected values from an independent source: a literal, a worked example, the documented file format in [workspace files](../../../docs/WORKSPACE_FILES_zh.md), or a recorded response. Recomputing the expectation the way production does passes by construction.
- Keep boundary fakes faithful to the real dependency. Prefer a real loopback server, a temp directory, or an in-memory repository over mocking collaborators inside the module.
- For Swing, create and dispose components on the EDT and follow the [headless guard](../swing-ui-test-headless-guard/SKILL.md).

## When red is impractical

When the only test path needs broad harness setup, production-only state, timing, or large unrelated fixtures, use the closest executable check instead: a CLI run, a loopback reproduction, or a [verification skill](../create-verification-skill/SKILL.md). A focused check beats a brittle test. Keep existing assertions unless the intended behavior changed, and say why.

## Report

Name the failing-before run and its failure, the passing-after run, and any nearby suite you ran. If failing-before evidence was not possible, say why and which check replaced it.

Inspired by [Matt Pocock's tdd](https://github.com/mattpocock/skills/blob/main/skills/engineering/tdd/SKILL.md) and [Lauren Tan's tdd](https://github.com/cursor/plugins/blob/main/pstack/skills/tdd/SKILL.md).
