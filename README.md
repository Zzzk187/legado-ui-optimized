<div align="center">

# 阅读 UI 优化版

[![Release](https://img.shields.io/github/v/release/Zzzk187/legado-ui-optimized?style=flat-square)](https://github.com/Zzzk187/legado-ui-optimized/releases)
[![License: GPL-3.0](https://img.shields.io/badge/License-GPL--3.0-blue.svg?style=flat-square)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%208.0%2B-green.svg?style=flat-square)](https://www.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.x-7F52FF.svg?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)

**Legado（开源阅读）的 Material 3 现代化改造分支**

基于 [LegadoTeam/legado](https://github.com/LegadoTeam/legado) 上游源码，专注界面现代化与性能优化，功能保持上游一致。

[下载最新版本](https://github.com/Zzzk187/legado-ui-optimized/releases/latest) · [更新日志](CHANGELOG.md) · [报告问题](https://github.com/Zzzk187/legado-ui-optimized/issues)

</div>

## 项目简介

在完整保留 Legado 全部阅读功能的前提下，对界面表现层与性能热路径进行了持续改造，所有改动均遵循功能语义不变的原则。

### UI 改造
- **Material 3 设计体系**：新增全局主题令牌（色彩 / 圆角 / 字阶 / 间距），亮暗色自动适配，兼容原有动态换肤
- **主界面底栏 MD3 化**：胶囊形毛玻璃底栏、精确圆角几何、亮暗双色验证
- **阅读页工具栏**：现代化样式重塑
- **订阅页**：去掉卡片化列表，图标与标题直接落在页面底色上，更清爽
- **夜间模式**：修复亮暗切换相关问题

### 性能优化（均保持功能语义不变）
- 代码热路径减少临时对象分配（PointF 复用、Paint 池等）
- 自动翻页重绘对齐 VSYNC、消除非对齐调度抖动
- 搜索书源由逐条 Room 查询改为批量 IN 查询
- 修复 N+1 查询与高频分配问题
- 绘制缓存（`canvasRecorder`）、排版 IO 线程化等（部分继承并复核自上游）

### 稳定性
- 9 大场景压力回归：冷启动 / Tab 切换 / 滚动 / 翻页 / 自动阅读 / 前后台 / 搜索 / 静置
- 全程 FATAL=0、ANR=0、OOM=0，内存静置回落稳定，无泄漏迹象

## 与原版的关系

- **上游**：[LegadoTeam/legado](https://github.com/LegadoTeam/legado)，原作者 [gedoor](https://github.com/gedoor)
- **本分支**：基于上游持续维护的 UI 优化分支
- **功能**：与上游保持一致，改造集中在 UI 表现层与性能热路径，不增删阅读业务功能
- **同步策略**：按需合入上游更新，冲突以保留本分支 UI 改造为前提解决

## 构建

与上游 Legado 一致，使用 Android Studio 或命令行 Gradle：

```bash
./gradlew assembleAppDebug   # 或 ./gradlew :app:assembleAppDebug
```

签名发布构建请参考上游文档。本项目不含任何签名私钥。

## 开源协议

本项目继承上游 Legado 的 [GPL-3.0 协议](LICENSE)。

- 原始版权归 Legado 作者及贡献者所有
- 本分支的修改部分同样以 GPL-3.0 开源
- 上游项目：[github.com/LegadoTeam/legado](https://github.com/LegadoTeam/legado)

## 致谢

感谢 gedoor 及 Legado 社区贡献者提供了如此优秀的开源阅读器。本分支所有 UI / 性能改造均建立在他们的工作之上。原版致谢列表见下方。

<details>
<summary>原版致谢（Grateful）</summary>

- org.jsoup:jsoup
- cn.wanghaomiao:JsoupXpath
- com.jayway.jsonpath:json-path
- com.github.gedoor:rhino-android
- com.squareup.okhttp3:okhttp
- com.github.bumptech.glide:glide
- org.nanohttpd:nanohttpd / nanohttpd-websocket
- cn.bingoogolapple:bga-qrcode-zxing
- com.jaredrummler:colorpicker
- org.apache.commons:commons-text
- io.noties.markwon:core / image-glide
- com.hankcs:hanlp
- com.positiondev.epublib:epublib-core
- com.github.Moriafly:LyricViewX
- io.github.rosemoe:editor

</details>
