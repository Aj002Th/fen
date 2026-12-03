---
name: Fen Worktree Workflow
description: 在 fen 仓库并行开发功能时使用：从最新 master 开 worktree、装独立开发版、手机人工验收后才合并、合并后更新 master 开发版并清理；正式版只在明确发版时更新
---

# Fen 并行开发流程

## 0. 开始前

1. 读 `AGENTS.md`。改 UI 还要读 `UI_GUIDELINES.md`。
2. **一个分支只做一件事**。大型重构、功能、图标迁移分开开分支，不要把三件事塞进一个 PR。
3. 确认当前手机上正在验收的构建：如果用户还在验收，**不要**往同一个开发版覆盖安装新构建。
4. 确认当前分支干净，没有未提交的临时改动。

## 铁律（不可跳过）

1. 新功能必须从**最新 master** 开 `feat/<name>` 分支，该分支的 worktree 放在 `fen` 的**同级目录** `fen-<name>`。
2. 每个分支一个开发版：`app.fen.dev.feat_<name>`，图标名 `Fen·feat_<name>`，可以和正式版同时安装。
3. **没有用户在手机上人工验收并明确说可以合并，禁止合并到 master。** 不要用「本地测试通过」代替人工验收。
4. 合并成功后必须清理 worktree、已合并分支和手机上的对应开发版。
5. 合并到手机后要更新的是 **master 开发版** `app.fen.dev.master`，不是正式版。
6. **正式版 `app.fen`（墨色 `Fen`）是用户日常使用的版本，只在用户明确要求发版时更新。** 日常合并、验收都用开发版；`fen.py release` 只用于发版。

## 步骤

### 1. 从最新 master 开 worktree

在 `fen` 主仓库目录执行：

```bash
python scripts/fen.py worktree new <name>
cd ../fen-<name>
```

- 自动 `fetch`，优先从 `origin/master`（没有远端时用 `master`）建分支
- 打印 worktree 路径、分支、开发版包名和下一步命令
- 需要让会话切到新目录时，用 `opencode.session.move`

### 2. 构建 + 安装开发版

```bash
python scripts/fen.py install --build
```

- 自动从 `output-metadata.json` 读取包名（即 `app.fen.dev.feat_<name>`），和正式版共存
- 真机和模拟器同时在线时优先真机；需要指定时加 `--serial <serial>`
- 查看设备：`adb devices -l`
- 需要投屏调试：`python scripts/fen.py mirror`
- 需要一键验收：`python scripts/fen.py accept`（会清空该开发版数据）
- 环境有问题先跑 `python scripts/fen.py doctor`

### 3. 生成演示数据（可选）

```bash
adb shell am start -a android.intent.action.VIEW -d "fen://debug/seed?count=300" -p app.fen.dev.feat_<name>
adb shell am start -a android.intent.action.VIEW -d "fen://debug/clear" -p app.fen.dev.feat_<name>
```

仅 debug 构建生效；正式版无效。

### 4. 手机人工验收

交给用户，并说明：

- 要打开哪个图标（`Fen·feat_<name>`，不是墨色 `Fen`）
- 本次验收的重点
- 等待用户明确确认

**此阶段不要合并，也不要覆盖安装新构建。**

如果用户提出修改：

1. 在当前分支改完
2. 重新构建、安装到同一个开发版
3. 重新走一遍关键验收点
4. 再次等待确认

### 5. 合并（用户确认后）

push 分支并在 GitHub 开 PR，使用 **Squash and merge**，合并后删除远端分支。

合并前确认：

- CI 通过（`build` + `scripts`）
- `./gradlew :app:testDebugUnitTest` 通过（含 `UiStyleGuardTest`）
- `python scripts/fen.py accept` 通过
- 浅色/深色关键页面截图已看过
- `git diff --check` 干净，`artifacts/` 没有被提交

合并后**只更新 master 开发版**，不要动正式版：

```bash
python scripts/fen.py install --build
```

- 得到的包名是 `app.fen.dev.master`，图标 `Fen·master`
- 用户确认合并完成，就打开 `Fen·master` 继续用
- 用户没有明确说「发版」之前，**不要**运行 `python scripts/fen.py release`

### 6. 清理

```bash
python scripts/fen.py worktree remove <name>
```

- squash merge 后远端分支被删除，脚本会自动识别并清理；如果识别不到，加 `--force`
- 未合并的分支会被拒绝
- 同时卸载手机/模拟器上的 `app.fen.dev.feat_<name>`
- 不会影响 `app.fen` 和 `app.fen.dev.master`

### 7. 发版（仅在用户明确要求时）

把用户手机上的墨色 `Fen` 换成新版本：

```bash
# 1) 修改 versionCode / versionName，提交
# 2) 构建 release 并安装 app.fen
python scripts/fen.py release
```

- 脚本会再次要求输入 `release` 确认，防止误操作
- 发版前确认 master 上的功能已验收，并提前通知用户更新

## 提交前检查

- [ ] 分支只包含这一件事
- [ ] `assembleDebug` 通过
- [ ] `testDebugUnitTest` 通过（含 UI 守卫）
- [ ] `fen.py accept` 11/11
- [ ] 真机验收通过，用户明确说可以合并
- [ ] 浅色/深色截图确认
- [ ] `git diff --check` 干净
- [ ] 没有提交 `artifacts/`、`local.properties`、签名文件

## 注意事项

- 验收脚本遇到 `uiautomator` 报 `UiAutomationService already registered` 时，重试或重启模拟器。
- 长页面验收不要靠压缩 UI 来适配脚本；优先让脚本滚动（`Session.scroll_to`）。
- 版本隔离：正式版 `app.fen`，开发版 `app.fen.dev.<分支>`，数据互不影响。
- **正式版 `app.fen` 只在发版时更新。** 日常开发、合并、验收都只用开发版。
- 临时发现的问题，未经用户同意前不要顺手改 master。
- 脚本在 Windows / macOS / Linux 通用；macOS / Linux 上用 `python3` 调用。
