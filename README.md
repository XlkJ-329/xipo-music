<div align="center">

<img src="docs/assets/logo.png" alt="汐珀音乐 Logo" width="112" height="112" />

# 汐珀音乐 · Xipo Music

**面向自建无损音乐库的纯原生 Android 播放器**  
*一个对象存储桶 + 一个原生 App · 零音频中转服务器 · 零 WebView · 零广告*

[![License: MIT](https://img.shields.io/badge/License-MIT-f97316.svg)](LICENSE)
[![Android CI](https://github.com/XlkJ-329/xipo-music/actions/workflows/android-ci.yml/badge.svg)](https://github.com/XlkJ-329/xipo-music/actions/workflows/android-ci.yml)
[![Release](https://img.shields.io/github/v/release/XlkJ-329/xipo-music?color=0ea5e9)](https://github.com/XlkJ-329/xipo-music/releases)
[![Android](https://img.shields.io/badge/Android-9.0%2B%20(API%2028%2B)-3ddc84?logo=android&logoColor=white)](android/app/build.gradle)
[![Kotlin](https://img.shields.io/badge/Kotlin-Compose%20%2B%20Media3%20%2B%20OpenGL%20ES%203.0-7f52ff?logo=kotlin&logoColor=white)](android/app/build.gradle)

**简体中文** | [English](README_EN.md) · [曲库接入与编译手册](docs/GUIDE.md) · [更新日志](CHANGELOG.md) · [设计博客](https://blog.xinbio.xyz/posts/xipo-music)

</div>

---

## ✨ 项目简介

**汐珀音乐（Xipo Music）** 是一款 100% 纯原生 Android 无损音乐播放器，基于 **Kotlin + Jetpack Compose + Media3 ExoPlayer + OpenGL ES 3.0** 从零构建。

它围绕极简克制的自建理念设计：**只需要任意对象存储（Cloudflare R2 / Backblaze B2 / S3 / 阿里云 OSS / 静态 HTTPS 目录）放置音频、封面、歌词与一份 `library.json`**，客户端即可直接通过 HTTPS Range 流式播放无损音频，把 32-bit 浮点听感增强、1024 点真实 PCM FFT 频谱分析、OpenGL 3D 声场渲染与智能缓存全部收敛在本地原生线程完成。

---

## 📸 实机界面预览

<p align="center">
  <img src="docs/screenshots/01-panorama-pure.webp" alt="全景沉浸隐藏播控模式" width="100%" />
  <br />
  <sub><b>全景沉浸（纯净模式）</b>：左右 3D 丝绒声波随真实鼓点同步外推，中央三行逐字歌词与巨幅首字柔焦水印</sub>
</p>

<table>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/02-home-clean.webp" alt="平板横屏主页仪表盘" />
      <br />
      <sub><b>平板横屏 Bento 主页</b>：动态封面取色时钟卡 + 快捷入口 + 个人歌单架</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/03-stage-queue.webp" alt="3D 音域回响舞台与播放队列" />
      <br />
      <sub><b>「音域回响」3D 舞台 + 队列抽屉</b>：1024 点实时 FFT 体素声浪地形，支持 360° 轨道交互</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="docs/screenshots/04-portrait-duo.webp" alt="手机竖屏首页与全景沉浸双景" />
      <br />
      <sub><b>手机竖屏独立布局</b>：对称双行播控栏 + 全景沉浸三行大字逐字歌词</sub>
    </td>
    <td width="50%" align="center">
      <img src="docs/screenshots/05-quality-enhance.webp" alt="听感增强与音质切换面板" />
      <br />
      <sub><b>实时 32-bit 流式听感增强</b>：原声无损 / 臻品母带 / 全景立体声无缝淡入切换</sub>
    </td>
  </tr>
</table>

---

## 🚀 核心特性

- **无损直连 & LFU-DA 智能缓存**
  - 直连任意 S3 / R2 / B2 / 静态 HTTPS `library.json` 曲库，零中转服务器。
  - 音频 + 封面（1 GB 独立持久缓存）+ 逐字歌词三件套协同落盘，支持 SHA-256 校验与断点续传。
  - 2G / 5G / 10G / 20G / 50G / 不限容量自动缓存，采用 **LFU-DA（带衰减频率加权）** 淘汰算法保护高播经典曲目；离线下载始终保存原始无损文件。
- **实时 32-bit 浮点零分配 DSP（`AudioEnhanceProcessor`）**
  - **原声无损**：DSP 管线原样直通（PCM 样本比特级不变，不经 EQ/滤波/增益处理；实际设备输出取决于 Android 音频路由）。
  - **臻品母带**：流式听感增强（四段立体声 EQ + 轻度总线动态 + 防削波软限幅，不改变离线原片）。
  - **全景立体声**：150 Hz 以下低音锚定中置 + 中高频 M/S 声场拓宽与阻尼早期反射。
  - 解码实时处理循环坚持零临时对象分配，配合 32 MB 无损内存缓冲显著降低播放期 GC 抖动风险。
- **真实 1024 点 PCM FFT + 四套 OpenGL ES 3.0 3D 舞台**
  - 直接从 Media3 解码 PCM 提取 128 对数频段与鼓点包络（~86 Hz 无锁总线），外放、蓝牙耳机、有线 DAC 均精准律动。

  | 舞台风格 | 视觉特征 | 适用场景 |
  | :--- | :--- | :--- |
  | **音域回响** | 3D 体素声浪地形 + 低音冲击波环，支持 360° 自由旋转与双指缩放 | 鼓点分明、层次丰富的流行与摇滚 |
  | **星河** | 深空多层星尘流带随频谱呼吸缓流，支持纯净隐藏底栏 | 夜间桌面常亮、纯音乐、氛围慢歌 |
  | **封面粒子** | 高密度专辑封面 3D 丝绸粒子阵 + 低音立体涟漪 | 封面色彩对比强烈的专辑 |
  | **全景沉浸** | 8D 左右分域丝绒声波 + 三行大字歌词 + 巨幅首字柔焦水印 | 沉浸读词、双语对照与桌面歌词 |

- **毫秒级逐字双语歌词（`Lyrics3DLayer` + `LyricsParser`）**
  - 独立正交直视渲染机位：拖拽旋转 3D 舞台时歌词始终端正不歪斜。
  - 支持结构化逐字 JSON（`schemaVersion = 1`）、Enhanced LRC、YRC/QRC 与标准 LRC，按字体像素实测逐字卡拉 OK 染色；内置四套可独立记忆参数的动效模板。
- **双端独立布局与高效率检索**
  - 平板横屏 Bento 仪表盘 & 手机竖屏紧凑对称播控栏独立设计。
  - 内置离线拼音全拼 / 首字母 / 100+ 歌手别称即时检索、多歌手拆分跳转、以及支持 5 语种滑块调权的无限续接私人推荐引擎。

---

## 🏗️ 系统架构

```mermaid
flowchart TB
    S["对象存储 / 静态 HTTPS<br/>(S3 · R2 · B2 · OSS · Nginx/Caddy)<br/>library.json + FLAC/Opus + Cover + Lyrics"]
    S -->|"Direct HTTPS Range Streaming<br/>(Zero Audio Proxy Server)"| A

    subgraph APP["Android 纯原生客户端 (Kotlin + Jetpack Compose)"]
        A["Media3 ExoPlayer<br/>(32 MB 无损缓冲 · MediaSession 锁屏播控)"]
        B["AudioEnhanceProcessor<br/>(零分配 32-bit 浮点 DSP)"]
        C["FftAudioProcessor<br/>(1024 点 Radix-2 FFT · ~86 Hz 无锁频谱总线)"]
        D["OpenGL ES 3.0 Renderer<br/>(四套 3D 舞台 · HDR Bloom · 正交直视 Lyrics3DLayer)"]
        E["Data & Cache Layer<br/>(LFU-DA 智能缓存 · 1GB CoverCache · 拼音搜索 · 私人推荐)"]
        A --> B --> C --> D
        A <--> E
    end

    F["可选轻量云同步服务<br/>(6 位 UID · 头像 · 收藏 · 歌单)"]
    E -. "可选解耦 REST Sync" .-> F
```

---

## ⚡ 3 分钟快速上手

### 方式一：直接体验开源版 APK（零代码）

1. 前往 [Releases](https://github.com/XlkJ-329/xipo-music/releases) 下载最新版 `xipo-music-native-*-oss.apk` 并安装（Android 9.0+）。
2. 首次打开内置**演播室 Demo 曲库**，无需配置即可直接体验 3D 声场舞台、实时 DSP 与逐字歌词。
3. 接入你自己的曲库：
   - 用本仓库自带的零依赖脚本生成 `library.json`：
     ```bash
     python tools/generate_library.py /path/to/your/music \
       --base-url "https://your-cdn.example.com/music" \
       --output /path/to/your/music/library.json
     ```
   - 将音频、封面、歌词和 `library.json` 上传至任意支持 HTTPS 的对象存储桶或静态站点。
   - 打开 App → **设置 → 通用 → 曲库来源 → 自定义直连桶** → 填入 `https://your-cdn.example.com/music/library.json` 即可。

详细清单规范、逐字歌词格式与可选云同步协议请阅读 **[曲库接入与本地编译手册](docs/GUIDE.md)**。

### 方式二：本地编译与单测

环境要求：**JDK 21**、**Android SDK（`compileSdk 36`，`minSdk 28`）**、**Python 3.10+**。

```bash
git clone https://github.com/XlkJ-329/xipo-music.git
cd xipo-music

# 1. 运行脱敏与图标完整性审计
python scripts/verify-release.py

# 2. 运行全部 40 项纯 JVM 单元测试并编译开源调试包
cd android
./gradlew testOssDebugUnitTest assembleOssDebug
```

编译产物位于 `android/app/build/outputs/apk/oss/debug/app-oss-debug.apk`。  
正式版双风味签名构建（环境变量注入，零密钥入库）请参考 [docs/GUIDE.md](docs/GUIDE.md#三本地编译与双风味oss--personal)。

---

## 📁 项目目录结构

```text
xipo-music/
├── android/                             # 纯原生 Android 工程 (Kotlin + Compose + GLSL)
│   └── app/src/
│       ├── main/java/icu/xinbio/xipo/music/
│       │   ├── MainActivity.kt          # 主入口与双端自适应壳
│       │   ├── XipoViewModel.kt         # 状态管理与播放/缓存调度
│       │   ├── audio/                   # Media3 核心、32-bit 零分配 DSP、1024 点 FFT
│       │   ├── gl/                      # OpenGL ES 3.0 四套 3D 舞台与正交逐字歌词层
│       │   ├── data/                    # 曲库解析、LFU-DA 缓存、歌词解析、拼音搜索、私人推荐
│       │   ├── model/                   # 数据模型
│       │   └── ui/                      # 平板 Bento 首页、手机双行播控栏、面板与详情页
│       └── test/                        # 40 项纯 JVM 单元测试 (DSP / LFU-DA / 歌词 / 离线缓存 / HTTP 206+If-Range / 万级压测)
├── docs/
│   ├── GUIDE.md                         # 曲库清单规范、本地编译与云同步接口手册
│   ├── assets/                          # 项目 Logo
│   └── screenshots/                     # 实机截图
├── scripts/
│   ├── verify-release.py                # 静态脱敏、密钥拦截、图标与 APK 签名完整性审计
│   ├── xipo-feed.py                     # 可选 OTA latest.json 清单生成脚本
│   └── icons.json                       # 启动图标 SHA-256 完整性清单
├── tools/
│   └── generate_library.py              # 一键扫描本地音频目录生成标准 library.json
├── signing.sha256                       # 官方发布版签名证书 SHA-256 公钥指纹
├── CHANGELOG.md
├── CONTRIBUTING.md
├── SECURITY.md
└── LICENSE                              # MIT License
```

---

## 🗺️ 后续演进路线图（Roadmap）

- **可靠性与性能基准**：持续完善弱网/断网离线体验（已完成自定义直连桶按 URL 独立缓存与断网兜底），补充真机长时间播放帧率、耗电与音频延迟实测数据。
- **代码模块化拆分**：将大体积 UI 与状态文件（如 `OverlayPanels.kt`、`XipoViewModel.kt`）按播放、曲库、缓存、推荐与同步领域逐步拆分，降低社区贡献门槛。
- **多协议音源扩展**：评估接入 **WebDAV / SMB** 与 **OpenSubsonic（Navidrome 等）** 音源适配层，复用现有 32-bit DSP、3D 声场与逐字歌词引擎服务更多 NAS / 自建音乐库用户。
- **安全与多端**：面向多人/公开共享场景提供服务端短期预签名参考方案，并按社区反馈评估 Android Auto 等扩展场景。

---

## 🛡️ 合规与安全声明

- **纯本地客户端**：本仓库仅提供纯原生播放器客户端源码与曲库清单工具，**不内置、不提供任何受版权保护的商业音乐资源**，亦不含任何私人密钥或私有服务配置。
- **用户自建合规**：自建曲库用户须自行确保所托管音频、封面与歌词文件的合法使用权。
- **安全审计**：CI 与构建脚本均集成 `scripts/verify-release.py`，确保开源构建不含私密凭证或非法嵌套文件。官方安装包可通过 [Releases](https://github.com/XlkJ-329/xipo-music/releases) 中的 `SHA256SUMS` 与根目录 `signing.sha256` 校验。

---

## 📄 开源协议

本项目采用 **[MIT License](LICENSE)** 开源，欢迎个人学习、自建曲库、二次开发与社区分享。

第三方开源依赖（AndroidX、Jetpack Compose、Media3 ExoPlayer、Coil、Pinyin4j 等）保留各自原始开源许可。
