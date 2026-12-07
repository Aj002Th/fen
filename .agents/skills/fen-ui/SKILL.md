---
name: fen-ui
description: Use whenever adding, editing, reviewing or restyling any Fen Android UI — Compose screens, components, themes, colors, spacing, typography, dialogs, bottom sheets, chips, buttons, icons, or interaction patterns. Also use when the user says a Fen page looks inconsistent, generic, or asks how UI should be built.
---

# Fen UI

Fen 的 UI 规范在仓库根目录 `UI_GUIDELINES.md`（唯一事实来源），协作硬规则在 `AGENTS.md`。改 UI 前先读这两份。

## 硬性检查

- 颜色只用 `Fen.colors`、`FenAccent`、`readableOn()`；禁止裸 `Color(0x…)`、`Color.White/Black`。
- 圆角只用 `FenRadius`：micro 8 / chipInner 10 / chip 12 / field 14 / tile 16 / card 22 / sheet 28；禁止裸数字。
- 间距用 `FenSpacing`：页面 20，底部 32（有底栏 96），卡片 18，行 14/12；尺寸用 `FenSize`。
- 页面头：根页 `PageHeader`，二级页 `FenTopBar`；根页右上角统一「搜索 + 设置」；设置行 `FenRow`；卡片 `FenCard`；交易行 `TransactionRow`。
- 交易行统一「点按编辑、长按删除」；空态/错误/完成态用 `FenState`，能下一步就带动作。
- 按钮 `FenButton` / `FenTextAction`；Chip `FenChip`；弹层 `FenSheet`；对话框 `FenDialog/FenConfirmDialog/FenInfoDialog`；开关 `FenSwitch`。
- 主按钮 ink + onInk；危险确认 expense + `destructive = true`；link 只做文字。
- 金额和数字加 `.money()`。
- 不直接使用 Material `AlertDialog`、`ModalBottomSheet`、`Button`、`TextButton`、`Checkbox`、`OutlinedTextField`。

## 图标

当前仍在迁移到 Material Symbols。迁移前：

- 新增图标优先复用现有语义，不要为同一个动作再造一个近似图标。
- 新增 Material 图标时先看 `UI_GUIDELINES.md` 的语义配对表；迁移完成后只允许从 `FenIcons` 取。
- 同一个动作只用一个图标：导入/导出、备份/恢复、上传/下载、删除/清空不要混用。

## 验证

```bash
./gradlew :app:testDebugUnitTest
```

`app/src/test/java/app/fen/ui/UiStyleGuardTest.kt` 必须通过。视觉改动还需浅色/深色各截图确认。

## 开发流程

功能/修复分支从最新 `origin/dev` 开 worktree，装 `app.fen.dev.<分支名>` 开发版；用户手机人工验收后才能合并到 `dev`。日常集成验收使用 `app.fen.dev.dev`；正式版只在发版时由 `dev` 合并到 `master`。详见 `.agents/skills/fen-worktree/SKILL.md`。

## 规范缺一条时

先判断它是「一次性例外」还是「会复用的规则」：

- 会复用 → 先加令牌/组件，再更新 `UI_GUIDELINES.md`，最后在页面使用。
- 一次性例外 → 在 PR 说明里写清楚原因，不要偷偷写裸值。
