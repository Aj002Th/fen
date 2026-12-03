# Fen 协作规则

## UI

- 改任何 Compose UI 前先读 `UI_GUIDELINES.md`；它是颜色、圆角、间距、组件和交互的唯一事实来源。
- 只使用 `Fen.colors` / `FenAccent` / `FenRadius` / `FenSpacing` / `FenSize` 和 `ui/components` 下的组件。
- 禁止裸 `Color(0x...)`、`Color.White/Black`、裸数字 `RoundedCornerShape`、Material `AlertDialog`、直接 `ModalBottomSheet`、Material `Button/TextButton`。
- 页面水平内边距 20dp；标准卡 22dp；小列表卡 16dp；弹层/对话框 28dp。
- 主按钮 ink 底 + `onInk`；危险确认 expense 底；`link` 只用于文字/链接。
- 金额和数字用 `.money()`。
- 图标只从 `ui/icons/FenIcons.kt` 取；禁止页面直接使用 `Icons.*` / `MaterialSymbols.*`。
- 根页右上角统一「搜索 + 设置」；交易行统一「点按编辑、长按删除」。
- 空态/错误/完成用 `FenState`；能直接下一步的空态必须带动作。
- 新增视觉令牌或组件时，先加到 `theme/` / `components/`，同步更新 `UI_GUIDELINES.md`。
- 提交前运行 `./gradlew :app:testDebugUnitTest`，`UiStyleGuardTest` 必须通过。

## Agent 技能

- 项目技能在 `.agents/skills/`，统一以 `fen-` 开头（`fen-worktree`、`fen-ui`），随仓库提交；不要装到全局。
- 第三方/本地技能也放在 `.agents/skills/` 下，但不会被 git 跟踪；各自保留 LICENSE。
- 规范的唯一事实来源是 `UI_GUIDELINES.md`；`AGENTS.md` 和技能只做入口和清单。

## 开发流程

- 新功能从最新 master 开 `feat/<name>` worktree，开发版包名 `app.fen.dev.feat_<name>`。
- 没有用户在手机上人工验收，不合并 master。
- 日常合并只更新 master 开发版 `app.fen.dev.master`；正式版 `app.fen` 只在明确发版时更新。
