---
name: Fen Worktree Workflow
description: 在 fen 仓库并行开发功能时使用：从最新 origin/dev 开 worktree、装独立开发版、手机人工验收后合并到 dev、合并后更新 dev 集成版并清理；master 只接受 dev 的发版 PR
---

# Fen 并行开发流程

## 0. 分支模型

- `master`：发版分支。只接受 `dev` 的发版 PR，不直接提交功能。
- `dev`：集成分支。所有功能、修复、杂务 PR 的目标分支。
- `feat/<name>`、`fix/<name>`、`chore/<name>`：从最新 `origin/dev` 拉出的工作分支。
- 发版：`release/x.y.z` 从 `dev` 拉出，只改 `version.properties`；先合并回 `dev`，再由 `dev → master` 发版 PR 触发 Release workflow。

## 0.1 开始前

1. 读 `AGENTS.md`。改 UI 还要读 `UI_GUIDELINES.md`。
2. **一个分支只做一件事**。大型重构、功能、图标迁移分开开分支。
3. 确认当前手机上正在验收的构建：如果用户还在验收，**不要**往同一个开发版覆盖安装新构建。
4. 确认当前分支干净，没有未提交的临时改动。
5. 先确认 `dev` 是最新的：`git fetch origin`。

## 铁律（不可跳过）

1. 工作分支必须从**最新 `origin/dev`** 拉出，不直接从 `master` 拉。
2. worktree 放在 `fen` 的**同级目录** `fen-<name>`，一个分支一个 worktree。
3. 每个分支一个开发版：`app.fen.dev.<分支名>`，可以和正式版同时安装。
4. **没有用户在手机上人工验收并明确说可以合并，禁止合并到 `dev`。** 不要用「本地测试通过」代替人工验收。
5. 功能 PR 的目标分支是 `dev`，不是 `master`。
6. 合并到 `dev` 后要更新的是 **dev 集成开发版** `app.fen.dev.dev`，不是正式版。
7. **正式版 `app.fen` 只在发版时更新。** 日常开发、合并、验收都只用开发版。

## 步骤

### 1. 从最新 dev 开 worktree

在 `fen` 主仓库目录执行：

```bash
python scripts/fen.py worktree new <name> --prefix feat
# 修复：--prefix fix
# 杂务：--prefix chore
```

- 自动 `fetch`，优先从 `origin/dev`（没有远端时用本地 `dev`）建分支。
- 分支名形如 `feat/<name>`、`fix/<name>`、`chore/<name>`，worktree 目录是 `../fen-<name>`。
- 打印 worktree 路径、分支、开发版包名和下一步命令。
- 需要让会话切到新目录时，用 `opencode.session.move`。

### 2. 构建 + 安装开发版

```bash
python scripts/fen.py install --build
```

- 自动从 `output-metadata.json` 读取包名（如 `app.fen.dev.feat_<name>`），和正式版共存。
- 真机和模拟器同时在线时优先真机；需要指定时加 `--serial <serial>`。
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

- 要打开哪个图标（如 `Fen·feat_<name>`，不是墨色 `Fen`）
- 本次验收的重点
- 等待用户明确确认

**此阶段不要合并，也不要覆盖安装新构建。**

如果用户提出修改：

1. 在当前分支改完
2. 重新构建、安装到同一个开发版
3. 重新走一遍关键验收点
4. 再次等待确认

### 5. 合并到 dev（用户确认后）

push 分支并在 GitHub 开 PR，**base 选择 `dev`**，使用 **Squash and merge**，合并后删除远端分支。

合并前确认：

- CI 通过（`build` + `scripts`）
- `./gradlew :app:testDebugUnitTest` 通过（含 `UiStyleGuardTest`）
- `python scripts/fen.py accept` 通过
- 浅色/深色关键页面截图已看过
- `git diff --check` 干净，`artifacts/` 没有被提交
- 没有修改 `version.properties`（只有 `release/*` 分支可以改）

合并后**只更新 dev 集成版**，不要动正式版：

```bash
git switch dev
git pull --ff-only origin dev
python scripts/fen.py install --build
```

- 得到的包名是 `app.fen.dev.dev`，图标 `Fen·dev`
- 用户可以在同一个开发版上连续验收已合并的多个改动

### 6. 清理

```bash
python scripts/fen.py worktree remove <name>
```

- 会按分支名自动识别前缀；判断是否已合并进 `dev`
- squash merge 后远端分支被删除，脚本会自动识别；如果识别不到，加 `--force`
- 未合并的分支会被拒绝
- 同时卸载手机/模拟器上的对应开发版
- 不会影响 `app.fen` 和 `app.fen.dev.dev`

### 7. 发版（仅在用户明确要求时）

1. 在 GitHub Actions 手动运行 **Prepare Release**，选择 `dev` 分支和递增方式。
2. 检查它创建的 `release/x.y.z → dev` PR，合并回 `dev`。
3. 在 `dev` 上完成集成验收后，由维护者开 **`dev → master`** 发版 PR。
4. 合并到 `master` 后，**Release** workflow 自动构建签名 APK、创建 tag 并发布 GitHub Release。
5. 需要把用户手机上的正式版换成新版本时，再执行：

```bash
git switch master
git pull --ff-only origin master
python scripts/fen.py release
```

- 脚本会再次要求输入 `release` 确认，防止误操作
- 发版前确认 `dev` 上的功能已验收，并提前通知用户更新

## 提交前检查

- [ ] 分支从最新 `origin/dev` 拉出
- [ ] 分支只包含这一件事
- [ ] `assembleDebug` 通过
- [ ] `testDebugUnitTest` 通过（含 UI 守卫）
- [ ] `fen.py accept` 11/11
- [ ] 真机验收通过，用户明确说可以合并
- [ ] 浅色/深色截图确认
- [ ] `git diff --check` 干净
- [ ] 没有提交 `artifacts/`、`local.properties`、签名文件
- [ ] PR 的 base 是 `dev`，不是 `master`

## 注意事项

- 验收脚本遇到 `uiautomator` 报 `UiAutomationService already registered` 时，重试或重启模拟器。
- 长页面验收不要靠压缩 UI 来适配脚本；优先让脚本滚动（`Session.scroll_to`）。
- 版本隔离：正式版 `app.fen`，开发版 `app.fen.dev.<分支>`，数据互不影响。
- **正式版 `app.fen` 只在发版时更新。** 日常开发、合并、验收都只用开发版。
- 临时发现的问题，未经用户同意前不要顺手改 `dev` 或 `master`。
- 脚本在 Windows / macOS / Linux 通用；macOS / Linux 上用 `python3` 调用。
