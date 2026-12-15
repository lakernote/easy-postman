---
name: fontsutil-font-usage
description: Change EasyPostman Swing typography while respecting the user's configured UI font size. Use for font changes to controls, dialogs, tabs, tables, and renderers.
---

# FontsUtil Font Usage

Use `FontsUtil.getDefaultFont(style)` for the configured base size and `FontsUtil.getDefaultFontWithOffset(style, offset)` for relative sizing. If only weight changes, derive the style from the current font to keep its size.

| Text role | Typical offset |
| --- | --- |
| Body | `0` or `-1` |
| Secondary text | `-1` or `-2` |
| Section or list title | `+1` |
| Dialog or detail title | `+1` or `+2` |

Use these as starting points. Fixed point sizes on regular controls bypass the user's base setting. For tight labels, use the [layout and localization guidance](../swing-flatlaf-miglayout-principles/SKILL.md) before reducing font size. Check the changed view at the configured size and at a larger size when the change affects scaling.
