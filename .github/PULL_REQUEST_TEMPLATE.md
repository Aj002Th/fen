## 改动

<!-- 一句话说明做了什么、为什么 -->

## 目标分支

- [ ] 功能 / 修复 / 杂务 PR：目标分支是 `dev`
- [ ] 发版 PR：`dev → master`，由维护者操作

> `master` 只接受来自 `dev` 的发布 PR。功能分支请从最新 `origin/dev` 拉出。

## 验收

- [ ] 已在真机/模拟器上完成人工验收
- [ ] `./gradlew :app:testDebugUnitTest` 通过（CI 也会跑）
- [ ] 本次 PR 没有修改 `version.properties`（`release/* → dev` 除外）
- [ ] UI 改动已附截图或录屏

## 关联

Closes #

<!--
发版流程：
1. 从 dev 拉 release/x.y.z，只改 version.properties，PR 到 dev
2. 合并回 dev，确认集成验收通过
3. 维护者开 dev -> master 发版 PR
4. 合并后 Release workflow 自动构建、打 tag、发布
-->
