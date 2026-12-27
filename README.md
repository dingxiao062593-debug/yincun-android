# 抖音视频图片下载

音存（Yincun）是一款安卓应用，支持下载抖音视频、抖音图集和 B 站视频。

作者：丁啸 · [bilibili](https://b23.tv/pAfdDuL)

## 功能

- 直接粘贴完整分享文案，自动识别并过滤无关文字、口令和链接。
- B 站单视频、分 P、可用清晰度选择。
- B 站主页 / 合集读取与批量下载。
- 抖音视频下载后无损封装为标准 MP4。
- 抖音 `note` / `slides` 图集逐张保存，安卓 10 及以上写入 `Pictures/音存`，下载记录可一次分享整组图片。
- 批量链接、下载进度、取消、失败重试、打开、分享和另存。

应用包名是 `cn.dingxiao.videosaver`，最低支持 Android 8.0（API 26）。

## 构建

这是一个不依赖 Gradle 的原生 Java 项目。构建脚本使用 ECJ、D8、aapt2、zipalign 和 apksigner。你需要准备：

- JDK 8；
- Android API 35 的 `android.jar`；
- Android build-tools 中的 `aapt2`、`zipalign`、`apksigner`；
- ECJ 和 D8。

然后按实际路径修改 [`build.py`](build.py) 中的工具链配置，运行：

```powershell
python build.py
```

脚本会在本地 `tools/signing/` 创建或读取签名密钥。签名密钥、密码和生成的 APK 不应提交到公开仓库。

## 测试

网页界面回归：

```powershell
node tests/ui-check.cjs
```

Java 解析与列表测试需要将项目类和 `org.json` 加入测试类路径后运行 `tests/ResolverCheck.java` 和 `tests/LibraryCheck.java`。`research/bili-test.txt` 与 `research/bili-play.txt` 是脱敏的离线测试夹具，媒体地址使用 `example.test`，不会下载真实视频。

当前限制：真实抖音内容可能要求官方网页验证；付费专享、DRM 和直播不支持。图集功能已通过离线结构夹具和网页界面测试，但不同抖音页面返回的字段和图片地址可能变化。项目没有把任何平台登录凭据、签名私钥或用户下载记录提交到仓库。

## 许可证

本项目以 MIT License 发布，详见 [`LICENSE`](LICENSE)。使用者应遵守所在地区法律、平台条款和内容版权要求，只下载自己有权保存的内容。
