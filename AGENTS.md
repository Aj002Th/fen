# Fen 协作规则

## UI

- 改任何 Compose UI 前先读 `UI_GUIDELINES.md`；它是颜色、圆角、间距、组件和交互的唯一事实来源。
- 只使用 `Fen.colors` / `FenAccent` / `FenRadius` / `FenSpacing` / `FenSize` 和 `ui/components` 下的组件。
- 禁止裸 `Color(0x...)`、`Color.White/Black`、裸数字 `RoundedCornerShape`、Material `AlertDialog`、直接 `ModalBottomSheet`、Material `Button/TextButton`/`Checkbox`/`OutlinedTextField`。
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

- `master` 是发版分支，只接受来自 `dev` 的发版 PR，不直接提交功能。
- `dev` 是集成分支；功能、修复、杂务分支都从最新 `origin/dev` 拉出，PR 目标也是 `dev`。
- 功能分支使用 `feat/<name>`、`fix/<name>` 或 `chore/<name>`，开发版包名 `app.fen.dev.<分支名>`。
- 没有用户在手机上人工验收，不合并到 `dev`。
- 日常集成验收使用 `dev` 开发版 `app.fen.dev.dev`；正式版 `app.fen` 只在明确发版时更新。
- 发版：`release/x.y.z` 分支从 `dev` 拉出并只改 `version.properties`，先合并回 `dev`；确认后开 `dev → master` PR，合并后由 Release workflow 构建、打 tag、发布。

### GitHub 仓库设置

- `master`：保护分支，要求 PR、至少 1 个批准、CI 通过、禁止直接 push。
- `dev`：保护分支，要求 PR、至少 1 个批准、CI 通过、禁止直接 push。
- 只允许维护者批准合并；功能 PR 的 base 选 `dev`。
- Release workflow 依赖 `RELEASES_ENABLED` 和签名 secrets，发版前确认已配置。
