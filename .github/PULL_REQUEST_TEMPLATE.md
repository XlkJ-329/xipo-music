## 变更摘要 / Summary

<!-- 请简明说明本次 PR 解决了什么问题或新增了什么能力 -->

## 关联 Issue / Related Issues

<!-- 例如 Closes #12 -->

## 自检清单 / Checklist

- [ ] 已运行 `python scripts/verify-release.py` 且全部 `PASS`（零私密配置、零密钥泄露）
- [ ] 已运行 `cd android && ./gradlew testOssDebugUnitTest` 且所有单元测试通过
- [ ] 如涉及 `AudioEnhanceProcessor` 或 `FftAudioProcessor`，已确认音频解码实时线程内无逐样本临时对象分配
- [ ] 如涉及 UI 改动，已检查手机竖屏与平板横屏双端表现（如方便请附截图）
