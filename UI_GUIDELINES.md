# Fen UI 规范

> 唯一事实来源。改任何 Compose UI 之前先读这一份；新增令牌或组件时同步更新本文与 `app/src/test/.../UiStyleGuardTest.kt`。

## 0. 原则

1. **克制**：黑白灰承担 95% 的界面，颜色只用于收支、危险和功能图标。
2. **令牌优先**：页面不写裸色值、裸圆角、裸字号；视觉值从 `theme` 取。
3. **一个角色一个组件**：返回栏、设置行、卡片、按钮、Chip、弹层、对话框只有一套实现。
4. **例外要显式**：确实需要特殊处理时，写在本文「例外」里，不在页面里悄悄破例。

## 1. 颜色

主题色通过 `Fen.colors` 获取，随浅色/深色切换。

| 令牌 | 浅色 | 深色 | 用途 |
|---|---|---|---|
| `bg` | #F4F5F7 | #0F1013 | 页面背景 |
| `surface` | #FFFFFF | #1A1C20 | 卡片、弹层、输入框 |
| `surfaceMuted` | #EEF0F4 | #24272C | 次要底、未选 chip、禁用底 |
| `ink` | #15171B | #F3F4F6 | 主文字、主按钮底 |
| `inkSoft` | #868C96 | #9BA1AB | 次级文字 |
| `inkFaint` | #B7BCC5 | #6B717B | 占位、极弱提示、箭头 |
| `divider` | #EFF1F4 | #2A2D33 | 分隔线 |
| `expense` | #F2583E | #FF6B52 | 支出、危险 |
| `income` | #17A467 | #35C98A | 收入、成功 |
| `link` | #2F6BFF | #6C9BFF | 文字链接、强调文字 |
| `warning` | #F2A93E | #F2B65C | 警告 |
| `onInk` | #FFFFFF | #15171B | ink 底上的前景 |
| `scrim` | 25% 黑 | 25% 黑 | 遮罩 |

固定语义色通过 `FenAccent` 获取，不随主题变化：分类、功能图标、来源品牌。

- 图标蓝用 `FenAccent.blue`（#3E8BF2），**不要**用 `link` 当图标底色。
- 分类/品牌色：`FenAccent.red / blue / green / amber / purple / cyan / gray`。
- 在任意彩色底上放文字或图标时，用 `readableOn(color)`，不要硬编码白字。

金额颜色：

- 单笔：支出 `expense`，收入 `income`。
- 汇总/结余：默认 `ink`；需要正负语义时用 `netColor(net)` 一类局部逻辑。
- 按钮：主操作 `ink` 底 + `onInk`；危险 `expense` 底 + 白；链接/文字操作用 `link`。

## 2. 圆角

只允许这 7 档，见 `FenRadius`：

| 令牌 | 值 | 用途 |
|---|---|---|
| `micro` | 8 | 进度条、极小标签、表格条 |
| `chipInner` | 10 | 分段内块、迷你 chip |
| `chip` | 12 | 筛选 chip、标签、日历格 |
| `field` | 14 | 搜索框、输入框 |
| `tile` | 16 | 小列表卡、内嵌面板、按钮 |
| `card` | 22 | 汇总卡、日账单卡、设置组、统计卡 |
| `sheet` | 28 | 底部弹层、对话框 |

禁止 18 / 20 / 24 / 26 / 32 等近似值。`MaterialTheme.shapes` 已映射到同一套值。

## 3. 间距与尺寸

见 `FenSpacing` / `FenSize`：

- 页面水平内边距：`screenH = 20dp`
- 大屏页面内容最大宽度：`contentMaxWidth = 720dp`，超过后居中，不把卡片拉满整块平板
- 页面顶部：`screenTop = 10dp`
- 页面底部：`screenBottom = 32dp`；有悬浮底栏时 `screenBottomWithBar = 96dp`
- 分组间距：`sectionTop = 20dp`
- 设置行：水平 14dp、垂直 12dp
- 主按钮高：52dp；紧凑按钮 50dp；圆形图标按钮 40dp；图标底 36/40dp
- 行内图标 18–20dp；返回箭头 40dp 圆钮

**例外**：全屏记账页为 5 列分类网格，仍使用 20dp 页面边距；数字键盘内部 8dp 间距。

## 4. 字体

使用 `MaterialTheme.typography`，不要写 `fontSize`。已定义：

- 金额：`displayLarge/Medium/Small`（48/38/28，Bold，紧字距）
- 页面标题：`headlineLarge`（32 Bold）、`headlineSmall`（20 SemiBold）
- 行标题：`titleLarge/Medium/Small`（18/15/14）
- 正文：`bodyLarge/Medium/Small`（15/13/12）
- 标签：`labelLarge/Medium/Small`（13/11/10）

所有金额和会跳动的数字必须加 `.money()`，它等价于 `fontFeatureSettings = "tnum"`。

## 5. 组件

### 页面头

- 根页（明细、统计）：`PageHeader(title, actions)`
- 二级页：`FenTopBar(title, onBack, actions)`
- 关于页这种无标题页：`FenTopBar(onBack = onBack)`

```kotlin
FenTopBar(
    title = "备份",
    onBack = onBack,
    actions = { CircleAction(Icons.Outlined.Settings, "设置", onClick) },
)
```

### 卡片

```kotlin
FenCard { ... }                       // 标准 22dp 内容卡
FenCard(radius = FenRadius.tile) { }  // 小列表卡/内嵌面板
```

卡片内容需要内边距时用 `contentPadding`；不要在卡片里再套一层 `Surface`。

### 按钮

```kotlin
FenButton("保存", onClick)                                  // ink 主按钮
FenButton("取消", onClick, tone = FenButtonTone.Secondary)  // 灰底
FenButton("删除", onClick, tone = FenButtonTone.Destructive, destructive = true)
FenTextAction("取消", onClick, tone = FenTextTone.Neutral)
FenTextAction("查看全部", onClick, tone = FenTextTone.Link)
```

- 主按钮默认整宽由调用方决定；弹窗/表单里通常 `Modifier.fillMaxWidth()`。
- 不要再直接使用 Material `Button` / `TextButton`。

### Chip / 选择

```kotlin
FenChip(label = "本月", selected = true, onClick = {})
FenChip(label = "支出", selected = true, onClick = {}, accent = Fen.colors.expense)
```

`Segmented` 用于页面级大分段（统计周期、支出/收入），`FenChip` 用于筛选和小选择。

### 设置行

```kotlin
FenRow(
    title = "分类管理",
    subtitle = "新增、编辑图标与颜色",
    icon = Icons.Outlined.Category,
    tint = FenAccent.amber,
    onClick = onOpenCategories,
)
```

需要自定义前导图标时传 `leading = { ImageBadge(...) }`；需要右侧徽标时传 `trailing`。
不要再写 `SettingItem` / `AboutRow` / `DataRow`。

### 弹层与对话框

```kotlin
FenSheet(onDismiss = { show = false }) {
    Column(Modifier.fillMaxWidth().padding(horizontal = FenSpacing.screenH).padding(bottom = 24.dp)) { }
}

FenConfirmDialog(
    icon = Icons.Outlined.Delete,
    iconTint = Fen.colors.expense,
    title = "删除这笔记录？",
    message = "删除后无法恢复。",
    confirmText = "删除",
    destructive = true,
    onConfirm = {},
    onDismiss = {},
)
```

自定义内容用 `FenDialog(title, message, content, actions)`；简单信息用 `FenInfoDialog`。
不要直接使用 `AlertDialog` 或 `ModalBottomSheet`。

### 状态页

```kotlin
FenState(
    title = "这个月还没有记录",
    message = "记下第一笔，之后这里会按天汇总",
    actionLabel = "记一笔",
    onAction = onAdd,
)
```

错误/完成用 `tone = FenStateTone.Error / Success`；需要额外按钮时用 `content` 槽。

### 图标

- 统一使用 **Material Symbols Rounded**，通过 `FenIcons` 语义层取用；页面不直接依赖 `MaterialSymbols` / `Icons`。
- 尺寸按场景收敛：微型 chip 12–14，行内/行首 16–20，功能/空态 24–28，圆形按钮 40；同一场景只选一个值，不要随手写 17/21/26。
- 同一动作只用一个图标：导入/导出、备份/恢复、上传/下载、删除/清空不要混用。
- 语义配对：
  - 导入 = `Download`（进入本机）
  - 导出 = `Upload`（离开本机）
  - 备份 = `Cloud` / 备份入口
  - 恢复 = `Restore`（归档还原）
  - 同步 = `Sync`
  - 上传/下载只用于网络传输，不用来表示导入/导出
  - 删除 = `Delete`，清空 = `DeleteSweep`
- 分类 key 在 `CategoryIcons` 里映射到 `FenIcons`；不要把 Material 图标名散落到页面。
- 分类语义：`transfer = SwapHoriz`、`refund = Replay`、`uncategorized = Label`、`saving = Savings`。

### 其它

- `AmountText`：大金额 + ¥ 前缀
- `IconBadge` / `ImageBadge` / `CircleAction`
- `SearchField`
- `FenTextField`：统一输入框，field 14dp 圆角；备份、导入、MCP 等表单不再直接用 Material `OutlinedTextField`
- `DayHeader` / `TransactionRow`
- `FenSwitch`
- `FenDragHandle`：可排序列表统一使用，36dp 无底色 + DragIndicator
- `FenState` / `EmptyState`（空态、错误、完成）
- `StatsCard` / `MetricTile` / `DonutLegend`
- `RowDivider(startInset = 64.dp)`：设置行；`70.dp`：交易行

## 6. 页面模板

```kotlin
// 二级页
LazyColumn(
    contentPadding = PaddingValues(
        start = FenSpacing.screenH,
        end = FenSpacing.screenH,
        bottom = FenSpacing.screenBottom,
    ),
) {
    item { FenTopBar(title = "标题", onBack = onBack) }
    item { SectionLabel("分组", Modifier.padding(top = 12.dp, bottom = 8.dp)) }
    item { FenCard { FenRow(...) } }
}
```

- 卡片列表：`FenCard { Column { FenRow; RowDivider(64.dp); FenRow } }`
- 交易列表：`FenCard { Column(vertical 4.dp) { TransactionRow; RowDivider(70.dp) } }`
- 弹层：`FenSheet` + 20dp 水平内边距 + 24dp 底部
- 对话框：`FenConfirmDialog` / `FenDialog`

### 6.1 导航与信息架构

- 根页只有「明细 / 统计」两个；两个根页右上角统一为 `[搜索] [设置]`。
- 「+」是独立悬浮圆钮，打开全屏记账层；根页与记账层之间不增加中间页。
- 数据操作收拢在「设置 → 数据 → 数据管理」：导入、导出、备份与云端同步、导入记录。
- 数据管理页首先是概览：本机记录数、分类数、导入次数、上次导入、云同步状态；下面才是操作入口。
- 设置只保留三组：**账本**（分类管理、图片导入）、**数据**（数据管理）、**应用**（统计看板、主题、本地 MCP、关于）。
- 二级页统一 `FenTopBar`；根页不显示返回，二级页显示圆形返回。

## 7. 交互规范

- **底部导航**：只有「明细 / 统计」两个根页；「+」是独立悬浮圆钮，打开全屏记账层。
- **全局动作**：两个根页右上角都放「搜索 + 设置」，不要只在一页提供。
- **交易行**：明细和搜索结果统一「点按编辑、长按删除」；不可点的行不要放箭头。
- **长按**：只用于交易行删除，其它列表不新增长按隐藏操作。
- **拖动排序**：分类管理、统计看板等可排序列表统一用 `FenDragHandle`，不要各页自己画抓手。
- **空态动作**：能直接下一步的空态必须带动作，例如「记一笔」「清除筛选」「去导入」。
- **删除/清空/重置/关闭同步**：必须二次确认；不可逆操作 `destructive = true`；文案写清后果。
- **底部弹层**：选择类用 `FenSheet`；多选用 `FenChip`；单选可用 `FenRow(showChevron = false) + Check`。
- **开关**：统一 `FenSwitch`。
- **反馈**：跨页面短提示用 Toast；页内校验用内联文案或 AddTransaction 的浮动 hint；不新增 Snackbar 体系。
- **加载**：整页加载用居中 spinner + 文案；按钮里只改文案（「正在连接…」），不要塞 spinner。
- **动效**：页面 260/180/120ms，页内状态 180ms；统一 `FenMotion`，不要自定义曲线。
- **触感**：FAB、危险确认、保存成功、数字键盘用确认触感；普通行点击不加。
- **撤销**：删除使用二次确认，不再叠加 Snackbar 撤销，避免两套机制。
- **返回**：二级页系统返回 + 顶部圆形返回；根页返回退出应用。
- **系统返回动画**：Manifest 保持 `enableOnBackInvokedCallback="false"`，返回统一走 NavHost 的左右 slide + fade。不要直接打开系统 predictive back：它会让整块 Activity 缩放，与 FenMotion 的页面滑动冲突；要做时必须先给 NavHost 接入 predictive 进度。

## 8. 文案

| 词 | 用法 |
|---|---|
| 笔 | 交易单位：63 笔、共 3 笔 |
| 记录 | 用户视角的一笔账：这个月还没有记录 |
| 流水 | 导入/备份/同步/审计的技术语境：写入 400 条流水 |
| 分类 / 账户 | 不用「类别」「账号」 |
| 导入 / 导出 / 备份 / 同步 | 固定用词 |

- 按钮用动词：保存、删除、清空、重置、关闭、取消。
- 日期：今天 HH:mm；M月d日 HH:mm；跨年用 yyyy年M月d日。
- 空态：标题说状态（「还没有调用记录」），副标题说下一步（「AI 调用 Fen 后会出现在这里」）。
- 设置行副标题：一句话，尽量 10 字以内，确保窄屏一行放下；状态类副标题写当前状态。

## 9. 禁止项

- `Color(0x...)` / `Color.White` / `Color.Black` 出现在 `theme/` 之外。
- `RoundedCornerShape(16.dp)` 这类裸数字；必须用 `FenRadius`。
- 直接使用 Material `AlertDialog`、`ModalBottomSheet`、`Button`、`TextButton`、`Checkbox`、`OutlinedTextField`。
- 在页面里复制 `SettingItem` / `AboutRow` / `SearchRow` / `DayHeader` / `SelectChip`。
- 同一角色同时存在 22/24、16/18 两种圆角。
- 把 `link` 蓝当图标底色。
- 金额不加 `.money()`。

## 10. 自动守卫

`app/src/test/java/app/fen/ui/UiStyleGuardTest.kt` 会扫描 `app/src/main/java/app/fen` 下的全部 Kotlin 源码，发现裸颜色、裸圆角、Material `AlertDialog`/`ModalBottomSheet`/`Button`/`TextButton`/`Checkbox`、直接 `OutlinedTextField` 或图标库引用就失败。

```bash
./gradlew :app:testDebugUnitTest
```

## 11. Agent 入口

- `AGENTS.md`：仓库级硬规则，OpenCode 每次会话自动加载。
- `.agents/skills/fen-ui/SKILL.md`：做 Fen UI 时自动触发，指向本文和检查清单。
- `.agents/skills/fen-worktree/SKILL.md`：并行开发、验收、合并、清理流程。
- `.agents/skills/` 下只跟踪 `fen-*` 项目技能；第三方技能本地安装，不提交。

规范只维护本文一份；`AGENTS.md` 和技能只做入口，不复制完整内容，避免三处漂移。

## 12. 提交前检查

- [ ] 没有新增裸色值 / 裸圆角
- [ ] 页面水平内边距 20dp，卡片 22dp，弹层 28dp
- [ ] 主按钮 ink，危险确认 expense，链接只做文字
- [ ] 金额使用 `.money()`
- [ ] 使用了现成组件，没有复制 SettingItem/AboutRow
- [ ] `UiStyleGuardTest` 通过
- [ ] 浅色/深色各看一遍关键页面
