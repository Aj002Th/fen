# Fen 协作规则

## UI

- 改任何 Compose UI 前先读 `UI_GUIDELINES.md`；它是颜色、圆角、间距、组件和交互的唯一事实来源。
- 只使用 `Fen.colors` / `FenAccent` / `FenRadius` / `FenSpacing` / `FenSize` 和 `ui/components` 下的组件。
- 禁止裸 `Color(0x...)`、`Color.White/Black`、裸数字 `RoundedCornerShape`、Material `AlertDialog`、直接 `ModalBottomSheet`、Material `Button/TextButton`。
- 页面水平内边距 20dp；标准卡 22dp；小列表卡 16dp；弹层/对话框 28dp。
- 主按钮 ink 底 + `onInk`；危险确认 expense 底；`link` 只用于文字/链接。
- 金额和数字用 `.money()`。
- 新增视觉令牌或组件时，先加到 `theme/` / `components/`，同步更新 `UI_GUIDELINES.md`。
- 提交前运行 `./gradlew :app:testDebugUnitTest`，`UiStyleGuardTest` 必须通过。

## 开发流程

- 新功能从最新 master 开 `feat/<name>` worktree，开发版包名 `app.fen.dev.feat_<name>`。
- 没有用户在手机上人工验收，不合并 master。
- 日常合并只更新 master 开发版 `app.fen.dev.master`；正式版 `app.fen` 只在明确发版时更新。
