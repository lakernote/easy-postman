---
name: swing-intellij-dialog-style
description: Style EasyPostman Swing dialogs, popups, wizards, and modal flows with the shared dialog surfaces, clear input and viewer states, and compact actions.
---

# Swing IntelliJ Dialog Style

- Use dialog chrome from `ToolWindowSurfaceStyle.applyDialogWindowChrome(...)`, which uses `ModernColors.getDialogChromeBackgroundColor()`. Keep frame chrome tied to `getWindowChromeBackgroundColor()`. Sidebar pop-outs such as Globals and Cookies already own a header. Use `skipDialogWindowChrome(dialog)` and mount their existing content directly.
- Use `applyDialogSurface(...)` for outer containers, `applyDialogSection(...)` for bordered non-editable groups, and `applyDialogFooter(...)` with `ModernButtonFactory` for actions. Prefer compact headers, one border per region, and thin separators. Keep wizard step indicators secondary to the current action.
- Keep read-only text viewers on `applyTextComponentDialogSurface(...)`. For list blank areas or informational list scroll panes, use `applyDialogList(...)` or `applyDialogListScrollPane(...)`. Give scrolled content enough inside padding before a fixed footer and separate fixed regions with a thin line.
- Give editable controls the input background, inner padding, and visible focus feedback. For an editable text area, use `applyDialogScrollPane(...)` and the shared `applyDialogInputBorder(..., focused)` on the appropriate scroll container. Check default, focused, and disabled states.
- Use `JSplitPane` when users need to resize the two sides. Use MigLayout columns for a fixed two-column form. Keep option descriptions subordinate to their radio labels. Use localized copy and UI-owned icons.

For focus rings or clipping, use the [layout guidance](../swing-flatlaf-miglayout-principles/SKILL.md). For sizing and hierarchy, use [FontsUtil guidance](../fontsutil-font-usage/SKILL.md). Verify the changed states in English and Chinese and run the closest existing tests when fitting, such as `StepIndicatorTest` for step indicators.
