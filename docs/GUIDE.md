# 汐珀音乐 · 曲库接入与本地编译手册

> 本文档面向希望自建个人无损曲库、本地编译 APK 或参与二次开发的开发者与用户。  
> 产品设计体验介绍：[《汐珀音乐：从个人音乐库到纯原生 3D 声场播放器》](https://blog.xinbio.xyz/posts/xipo-music)

---

## 一、零代码接入你自己的曲库（推荐）

直接从 [GitHub Releases](https://github.com/XlkJ-329/xipo-music/releases) 安装开源版 `xipo-music-native-*-oss.apk`，无需配置编译环境：

1. 将你的音频文件（FLAC / MP3 / M4A / WAV / Opus）、封面图与歌词文件整理在本地目录中。
2. 使用仓库自带工具 [`tools/generate_library.py`](../tools/generate_library.py) 一键生成标准 `library.json` 清单：
   ```bash
   python tools/generate_library.py ./my-music \
     --base-url "https://your-cdn.example.com/music" \
     --output ./my-music/library.json
   ```
3. 将整个目录（音频、封面、歌词及 `library.json`）上传至任意支持 HTTPS 直链的对象存储或静态服务器（Cloudflare R2、Backblaze B2、Amazon S3、阿里云 OSS、MinIO 或自有 Nginx / Caddy）。
4. 打开汐珀音乐 → 右上角 **设置 → 通用 → 曲库来源** → 切换为 **自定义直连桶** → 填入你的 `https://your-cdn.example.com/music/library.json` → 保存并刷新曲库即可。

> **封面缓存小贴士**：建议为对象存储桶配置合理的 `Cache-Control`；即使未配置缓存头，客户端内置的 `CoverImageCache`（默认上限 1 GB）也会强制持久化缓存专辑封面。

---

## 二、`library.json` 曲库清单格式规范

客户端由 `CatalogRepository.kt` 解析 `library.json`，支持绝对 URL，也支持相对于清单来源域名的路径（如 `/music/audio/...`）：

```json
{
  "version": 2,
  "generatedAt": "2026-12-25T00:00:00Z",
  "tracks": [
    {
      "id": "a1b2c3d4e5f6...",
      "title": "曲目名称",
      "artist": "歌手A / 歌手B",
      "album": "专辑名称",
      "duration": 245.6,
      "bits": 16,
      "sampleRate": 44100,
      "channels": 2,
      "size": 28451024,
      "sha256": "64位小写十六进制音频SHA256校验值",
      "url": "https://cdn.example.com/music/audio/track01.flac",
      "hq": {
        "url": "https://cdn.example.com/music/hq/track01.opus"
      },
      "cover": {
        "url": "https://cdn.example.com/music/covers/track01.jpg"
      },
      "lyrics": {
        "url": "https://cdn.example.com/music/lyrics/track01.lrc",
        "synced": true,
        "word": {
          "url": "https://cdn.example.com/music/word-lyrics/track01.json",
          "schemaVersion": 1
        }
      }
    }
  ]
}
```

### 字段说明

- **必填字段**：`url`、`title`、`artist`（建议提供真实 64 位小写 `sha256` 与 `size`，用于断点校验与智能缓存管理）。
- **可选高品省流源**：`hq.url`（或顶层 `hqUrl`），切换至「高品质 HQ」时优先使用，未提供时自动回退无损 `url`。
- **多歌手拆分**：`artist` 用 `/`、`、` 或 `,` 分隔即可在歌曲详情页分别跳转到对应歌手页。
- **歌词优先级**：若同时提供 `lyrics.word.url` 与 `lyrics.url`，客户端优先加载毫秒级逐字 JSON，失败时自动降级 `.lrc`（`.lrc` 本身兼容 Enhanced LRC `<mm:ss.xx>`、YRC 与 QRC 行内时间戳）。

### 结构化逐字歌词 JSON 格式（`schemaVersion = 1`）

```json
{
  "schemaVersion": 1,
  "meta": { "offset": "0" },
  "lines": [
    {
      "start": 12450,
      "end": 16200,
      "text": "借太白酒承少陵愁",
      "translation": "可选双语译文（外语歌自动居中排在主歌词下方）",
      "words": [
        { "start": 12450, "end": 12880, "text": "借" },
        { "start": 12880, "end": 13400, "text": "太" }
      ]
    }
  ]
}
```

时间单位均为**毫秒**；若不提供 `words`，客户端会平滑回退为整行推进。

---

## 三、本地编译与双风味（`oss` / `personal`）

### 环境要求

- **JDK 21**（`compileOptions` 与 `kotlinOptions` 均为 JVM 21）
- **Android SDK**：`compileSdk 36`，`minSdk 28`（Android 9+）
- **Python 3.10+**（用于运行 `scripts/verify-release.py` 静态安全检查）

### 1. 编译开源调试版（零密钥配置）

```bash
cd android
./gradlew testOssDebugUnitTest assembleOssDebug
```

- **全部 40 项单元测试**（32-bit DSP、LFU-DA 智能缓存淘汰、逐字歌词解析、自定义直连桶离线缓存与格式识别、HTTP 206 + `If-Range` 断点续传与 `.part` 清理、万级曲库检索压测、文件存储完整性与路径防穿越）在纯 JVM 环境运行，无需模拟器。
- **Windows 路径提示**：请将仓库克隆在**纯英文路径**下运行 Gradle 单测，避免 Windows JVM 对含中文路径的 classpath 解析失败。
- 产物路径：`android/app/build/outputs/apk/oss/debug/app-oss-debug.apk`

### 2. 编译自有签名正式版

正式版签名通过**环境变量**注入（严禁将密钥文件放进仓库目录）：

| 环境变量 | 说明 |
| :--- | :--- |
| `XIPO_KEYSTORE` | 你的 `.jks` / `.p12` 签名文件绝对路径（必须在项目目录之外） |
| `XIPO_KEYSTORE_PASS` | Keystore 密码 |
| `XIPO_KEY_ALIAS` | 签名别名 |
| `XIPO_KEY_PASS` | Key 密码 |

生成自有 keystore 后，将证书 SHA-256 指纹写入根目录 `signing.sha256`，运行：

```bash
cd android
./gradlew :app:verifyXipoSigning assembleOssRelease
```

### 3. 可选：编译内嵌私有桶直连的 `personal` 风味

> [!WARNING]
> **安全边界提示**：`personal` 风味会把只读对象存储凭据打包进客户端并在端侧完成请求签名，**仅限个人私有设备自用，严禁公开分发或外传安装包**（即使为只读凭据，安装包外泄仍可能导致曲库泄露与流量滥用）。如需面向多人共享或公开运营，请改用服务端下发短期预签名 URL 或动态授权接口。

如果你希望个人私用设备免配置直连私有对象存储桶，可额外提供环境变量构建 `assemblePersonalRelease`：

- `XIPO_B2_ORIGIN` / `XIPO_B2_REGION` / `XIPO_B2_CATALOG`：S3 兼容桶域名、区域与清单对象 Key
- `XIPO_AUTH_URL`（可选）：自建账号与云同步服务根地址（如 `https://auth.example.com/api/v1/`）
- `XIPO_FEED_ROOT`（可选）：自建 OTA 更新清单 `latest.json` 根地址

---

## 四、可选云同步协议概览

客户端无需任何后端即可 100% 离线/直连运行。若希望自建跨设备收藏、歌单与头像同步服务，可按 `NativeAuthRepository.kt` 实现以下轻量 REST 接口（Bearer Token 鉴权）：

- `POST /auth/register`、`POST /auth/login`、`POST /auth/logout`
- `GET /me`：返回 `{ uid, username, numericUid, avatarUpdatedAt }`
- `PUT /profile/avatar`（原始 `image/jpeg` 或 `image/webp` 字节，≤ 64 KB）与 `GET /profile/avatar/{numericUid}`（支持 `ETag` / `If-None-Match` 304）
- `GET /sync/snapshot` & `POST /sync/operations`：收藏增量同步（带 `baseRev` 冲突解决）
- `POST /sync/library`：自建歌单 CAS 版本合并同步
- `POST /analytics/events` & `GET /analytics/profile` & `GET /analytics/retention`：跨设备听歌偏好与缓存保护评分

---

## 五、二次开发红线

1. **音频线程零分配**：`AudioEnhanceProcessor.StereoDspKernel` 与 `FftAudioProcessor` 运行在 Media3 解码实时线程，严禁在逐样本循环内分配临时对象（包括 `Pair` 装箱或集合创建）。
2. **歌词与 3D 舞台分离机位**：`XipoStageRenderer.kt` 对 3D 舞台使用轨道相机，对 `Lyrics3DLayer` 使用固定正交直视相机，保证拖拽旋转舞台时歌词始终水平端正。
3. **离线下载保留原片**：实时 DSP 增强仅作用于在线/本地播放流，离线下载始终持久化原始无损文件。
4. **发布前安全审计**：提交或打包前请运行 `python scripts/verify-release.py`，确保未混入私有密钥或非预期文件。
