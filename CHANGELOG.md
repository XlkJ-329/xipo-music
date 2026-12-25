# 更新日志 / Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 与 [语义化版本 (SemVer)](https://semver.org/lang/zh-CN/) 规范。

## [Unreleased]

### Fixed
- **严格校验 HTTP 206 `Content-Range` 与 `If-Range` / `ETag` 一致性（`AudioCacheManager`）**：收到 `206 Partial Content` 时严格验证 `Content-Range` 起始偏移、总长度与校验器（`ETag` / `Last-Modified`）；若服务端返回错位 Range 区间或远端文件已更新，立即拒绝该响应、丢弃不可信 `.part` 并自动发起干净全量重下，彻底避免无哈希曲库拼出损坏文件。
- **将 `.part` 临时文件纳入容量统计与过期自动淘汰（`AudioCacheManager`）**：`stats()` 真实计入自动缓存与离线目录中的 `.part` / `.part.meta` 占用；新增 72 小时过期清理（跳过进行中任务），并在 `trimCache()` 容量超限时优先回收非活跃 `.part` 临时文件。

### Added
- 新增 4 项 `AudioCacheResumeTest` 回归测试（含错位 206 复现、`ETag`/`If-Range` 文件变更与陈旧 `.part` 清理）及 `CatalogScaleBenchmarkTest`（10,000 首曲库解析 + 拼音/别称索引与检索基准测试），纯 JVM 单元测试扩充至 **40 项**。

## [v1.0.15] - 2026-12-26

### Fixed
- **真正实现 HTTP Range 206 断点续传（`AudioCacheManager`）**：下载中断或网络超时时保留 `.part` 临时进度，重试自动携带 `Range: bytes=<offset>-` 续传拼接；仅在完整性/哈希校验失败时清理损坏临时文件，并兼容不支持 Range（回 200）与 `416` 边界响应。
- **自定义直连桶断网崩溃与离线缓存缺失（`CatalogRepository`）**：为 `CatalogSourceMode.CUSTOM` 增加按 URL 哈希隔离的本地磁盘缓存、冷启动优先读缓存（配合现有 SWR 后台静默刷新）以及断网/超时/异常 JSON 时的安全降级兜底。
- **修复 `--skip-hash` 缺失 SHA-256 导致的下载校验失败与缓存碰撞**：无内容哈希的曲目自动基于 URL 生成唯一稳定缓存键并标记 `hasContentHash = false`，避免多首曲目共用全零哈希或在下载后错误触发 SHA-256 失败。
- **修复离线转存可能出现“假成功”（`AudioCacheManager` + `Store.promote`）**：加固跨挂载点原子转存回退逻辑，并校验目标文件确实落盘至 `offline` 目录后才返回成功。
- **修复音频格式与采样率元数据硬编码**：按显式 `format`/`codec` 或 URL 扩展名真实识别 `FLAC / WAV / MP3 / M4A / AAC / OPUS / OGG` 等格式，不再强制将低采样率夹紧至 44100 Hz 或写死 `FLAC`；同步让 `tools/generate_library.py` 显式输出 `format` 字段。

### Added
- 新增 `CatalogRepositoryTest.kt`（8 项）与 `AudioCacheResumeTest.kt`（6 项，内置真实本地 HTTP 206 断点续传联调），纯 JVM 单元测试增至 **35 项**。
- 在 `README.md` / `README_EN.md` 补充后续演进路线图，并在 `docs/GUIDE.md` 中补充 `personal` 风味静态只读凭据的安全边界警示。

### Changed
- 修正 `README.md`、`README_EN.md` 与 `AudioEnhanceProcessor.kt` 注释中的技术表述，将「零拷贝直通 / 彻底消除 GC 卡顿」统一为更严谨的「DSP 管线原样直通（PCM 样本比特级不变）/ 核心处理循环零临时对象分配，显著降低 GC 抖动风险」。

## [v1.0.14] - 2026-12-25

### Added
- 首次公开发布 **汐珀音乐（Xipo Music）** 纯原生 Android 开源版（MIT License），内置演播室 Demo 曲库与自定义 S3 / R2 / B2 / 静态 HTTPS `library.json` 直连配置。
- **零分配 32-bit 浮点流式 DSP（`AudioEnhanceProcessor`）**：支持「原声无损」「臻品母带」「全景立体声」实时无缝淡入切换，离线下载始终保存原始无损文件。
- **1024 点 Radix-2 PCM FFT 与四套 OpenGL ES 3.0 3D 舞台**：
  - `音域回响`（3D 体素声浪地形 + 低音冲击波环，支持 360° 轨道交互与双指缩放）
  - `星河`（深空多层星尘流带 + 纯净隐藏底栏模式）
  - `封面粒子`（高密度 3D 丝绸粒子封面 + 低音立体涟漪）
  - `全景沉浸`（8D 左右分域丝绒声波鼓点脉冲 + 三行大字歌词 + 巨幅首字柔焦水印）
- **毫秒级逐字双语歌词（`Lyrics3DLayer` + `LyricsParser`）**：独立正交直视渲染机位，兼容结构化逐字 JSON、Enhanced LRC、YRC/QRC 与标准 LRC，支持四套可独立调参的歌词动效模板。
- **LFU-DA 智能缓存与 1 GB 封面持久化缓存**：保护高播经典曲目，音/图/词三件套统一落盘，支持 SHA-256 完整性校验与断点续传。
- **双端独立自适应 UI**：平板横屏 Bento 仪表盘与手机竖屏紧凑对称播控栏，内置全拼/首字母/歌手别称搜索及多语种可调权私人推荐引擎。
- 随仓附带 21 项纯 JVM 单元测试、`scripts/verify-release.py` 静态安全审计脚本与 `tools/generate_library.py` 本地曲库清单生成工具。

### Changed
- 开源许可正式统一为 **MIT License**。
- 将 32 MB 无损内存缓冲与后台预缓存错峰，消除播放初期抢带宽导致的卡顿。
