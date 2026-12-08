# Fen · 分

一个开源、克制的 Android 记账应用。

没有账号，账单默认只保存在本机。联网只用于检查更新，以及你主动开启云端同步后连接自己的 WebDAV。

| 明细 | 记账 | 统计 | 搜索 |
| :---: | :---: | :---: | :---: |
| <img src="screenshots/bills.png" width="200" /> | <img src="screenshots/add.png" width="200" /> | <img src="screenshots/stats.png" width="200" /> | <img src="screenshots/search.png" width="200" /> |

## 功能

- **记账**：支出 / 收入、单层自定义分类、精确到分钟的时间、备注、自定义数字键盘。
- **明细**：按月查看，支出 / 收入 / 结余汇总卡，按天分组与日小计；点按编辑，长按删除。
- **搜索**：按关键词、类型、时间、金额筛选，支持排序与结果汇总。
- **统计**：周 / 月 / 年 / 全部 / 自定义范围；分类占比、分类排行、收支趋势、累计结余、收支对比、星期分布、账单汇总。看板内容与顺序可调整。
- **分类**：自定义名称、图标与颜色；已有流水的分类不可删除。
- **导入**：自动识别微信、支付宝、京东、美团、iCost、鲨鱼记账、一木记账、木木记账、钱迹、团团记账等账单，也支持通用 CSV / Excel；导入前可预览与调整分类，导入记录按批次管理。
- **导出**：账单 CSV 与导入模板。
- **备份**：完整 JSON 备份与恢复。
- **云端同步**：接你自己的 WebDAV；端到端加密，按条合并，两台手机各自记的账都留得住。
- **更新**：应用内检查并安装新版本，来源为 GitHub Release。
- **外观**：跟随系统 / 浅色 / 深色。

## 本地 MCP

内置本地 MCP 服务，让同一 WiFi 下的 AI 客户端读取账本，按需临时开放写入：

- 在「设置 → 本地 MCP」开启服务，页面上有可直接粘贴给 AI 客户端的配置。
- 只读工具包括账单概览、明细、汇总与分类；写入默认关闭，开启时可选择 5/15/30/60 分钟。
- 每次调用都会记入本地审计库，可在「调用记录」里查看、导出并整批撤销。
- 只在局域网内监听，不经过云端；正式版默认端口 8067，开发版按包名自动分配。

## 隐私

应用只申请检查更新与云端同步所需的网络、安装权限。默认不联网：启动时（最多每小时一次）或你点击检查更新时访问 GitHub Release；只有你主动开启云端同步后，才会连接你填写的 WebDAV。账单默认只写入应用私有目录；云端上传的是整份加密文件，网盘上看不到账，同步密码与网盘密码只留在本机。本地 MCP 只在你开启后、于同一局域网内提供访问。导出和备份文件由你自行选择保存位置。系统备份/换机可能包含本机账本，Fen 不会主动上传；要绝对只在本机，可在系统设置里关闭 Fen 的备份。

## 构建

需要 JDK 17 或更高版本，以及 Android SDK（Platform 37）。

```bash
git clone https://github.com/Aj002Th/fen.git
cd fen

# macOS / Linux
./gradlew :app:assembleDebug

# Windows
gradlew.bat :app:assembleDebug
```

产物位于 `app/build/outputs/apk/debug/app-debug.apk`。目前尚未上架应用商店，构建后直接安装即可。

运行单元测试：

```bash
./gradlew :app:testDebugUnitTest
```

运行 Compose 组件测试（需要已启动的模拟器或真机）：

```bash
./gradlew :app:connectedDebugAndroidTest
```

界面规范见 [UI_GUIDELINES.md](UI_GUIDELINES.md)：颜色、圆角、间距、组件与交互都以那份文档为准。

## 分支与发布

- `master`：发版分支，只接受来自 `dev` 的发布 PR。
- `dev`：集成分支，日常功能、修复和杂务 PR 都合并到这里。
- 功能分支从最新 `origin/dev` 拉出，开发版包名为 `app.fen.dev.<分支名>`；`dev` 自己的集成版是 `app.fen.dev.dev`。
- 发版：`release/x.y.z` 从 `dev` 拉出并只修改 `version.properties`，先合并回 `dev`；确认后开 `dev → master` PR，合并到 `master` 后由 Release workflow 构建、打 tag 并发布。
- 正式版 `app.fen` 只在明确发版时更新。

## 技术栈

Kotlin · Jetpack Compose · Material 3 · SQLite。minSdk 26，targetSdk 37。

## License

[Apache License 2.0](LICENSE)
