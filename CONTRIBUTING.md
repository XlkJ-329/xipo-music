# 贡献指南 / Contributing to Xipo Music

感谢你关注 **汐珀音乐（Xipo Music）**！无论是修复 Bug、优化 3D 着色器、改进音频 DSP，还是完善文档与曲库工具，都非常欢迎提交 Issue 或 Pull Request。

## 开发环境要求

- **JDK 21**（`compileOptions` 与 `kotlinOptions` 均为 JVM 21）
- **Android SDK**：`compileSdk 36`，`minSdk 28`（Android 9+）
- **Python 3.10+**（用于运行 `scripts/verify-release.py` 脱敏与完整性审计）

## 快速开始

```bash
git clone https://github.com/XlkJ-329/xipo-music.git
cd xipo-music

# 1. 运行脱敏与图标完整性检查
python scripts/verify-release.py

# 2. 运行全部纯 JVM 单元测试并构建开源调试版
cd android
./gradlew testOssDebugUnitTest assembleOssDebug
```

## 核心架构红线（PR 必检）

1. **音频线程零分配原则**
   - `AudioEnhanceProcessor` 与 `FftAudioProcessor` 运行在 Media3 48kHz+ 实时解码线程。
   - **严禁**在逐样本循环内分配临时对象（如 `Pair`、数组、集合或装箱基础类型），避免触发周期性 GC 导致音频爆音/卡顿。
2. **歌词与 3D 舞台分离机位**
   - 3D 舞台使用可拖拽轨道相机，`Lyrics3DLayer` 使用固定正交直视相机，确保旋转 3D 舞台时歌词始终端正可读。
3. **离线下载永不破坏原始无损**
   - 实时 DSP 增强仅作用于播放管线；离线下载必须保留对象存储上的原始音频文件与配套封面、逐字歌词。
4. **开源版零私密配置**
   - 严禁将任何个人密钥、keystore、`.env`、私人存储桶凭据或私有域名提交进仓库。
   - 提交 PR 前请务必运行 `python scripts/verify-release.py` 确保输出 `PASS`。

## 分支与提交规范

- 请从 `main` 分支切出功能/修复分支（如 `feat/webdav-helper`、`fix/lyrics-sync`）。
- 建议使用 [Conventional Commits](https://www.conventionalcommits.org/) 风格：
  - `feat:` 新功能
  - `fix:` Bug 修复
  - `perf:` 音频/渲染性能优化
  - `docs:` 文档改进
  - `refactor:` 代码重构
  - `test:` 补充测试
- 涉及 UI 调整的 PR，请尽量附上**手机竖屏**与**平板横屏**实机或模拟器截图。

## 许可协议

向本仓库提交的代码贡献将默认遵循项目根目录的 [MIT License](LICENSE)。
