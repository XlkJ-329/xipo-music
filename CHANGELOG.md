# 更新日志 / Changelog

本项目遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/) 与 [语义化版本 (SemVer)](https://semver.org/lang/zh-CN/) 规范。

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
