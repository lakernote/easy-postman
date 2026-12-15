---
name: swing-flatlaf-miglayout-principles
description: Fix EasyPostman Swing form and tool-window layouts using FlatLaf and MigLayout, including clipped focus rings, localized labels, dense controls, and rounded-card repaint issues.
---

# Swing FlatLaf MigLayout Principles

## Forms and focus

- When a field clips on focus, inspect the MigLayout of the form and the immediate child layout placing the control. Try `novisualpadding` on the affected layouts. Simplify surrounding borders next, then adjust gaps and insets. Prefer a simple line, separator, or empty border around dense forms. The [Kafka connection form](../../../easy-postman-plugins/plugin-kafka/src/main/java/com/laker/postman/plugin/kafka/connection/ui/KafkaConnectionPanel.java) shows the existing pattern.
- In a dense connection row with `EasyJSpinner`, MigLayout's baseline calculation can inflate the row. Use `ConnectionToolbarUi.FORM_CONTROL_HEIGHT` as the row height when that happens and check the configured font size. Reuse the same column constraints across rows whose labels and inputs must line up.

## Localized and narrow layouts

- Test width with both English and Chinese text. Inspect `growx`, `wmin 0`, fixed preferred widths like `[pref!]`, and `shrink 0` before changing typography. Keep primary controls and labels readable, and give truncated metadata or values a tooltip or detail view with the full text.
- For a fixed-width list, put a variable-width title on its own growable row. Put metadata and a compact badge on a second row. Use a short surface-specific i18n key if the full status belongs in the detail view. Check sibling renderers that share the layout, such as installed and marketplace plugin lists.
- Measure custom-painted text with `FontMetrics` for the actual font. Use concise localized action labels and give icon-only controls tooltips and accessible names. Follow [FontsUtil guidance](../fontsutil-font-usage/SKILL.md) for typography changes.

For rounded cards, split panes, tab baselines, and theme ownership, see [tool-window chrome](references/tool-window-chrome.md). For modal surfaces, see [dialog styling](../swing-intellij-dialog-style/SKILL.md).

## Verification

Focus the affected text field and combo box and check the entire focus ring on both. For width changes, check the longest English and Chinese labels at the affected window size and the full-text path for any truncated value. Prefer a width-budget or component-state test for a regression that can be expressed directly. Check native focus and clipping on a desktop.
