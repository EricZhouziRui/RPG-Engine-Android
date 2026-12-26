# 内测发布流程

1. 固定 applicationId 为 `com.rpgengine.app`。在 app/build.gradle.kts 增加 versionCode，更新三段式 versionName。
2. 使用原发布机器的签名密钥。当前内测沿用本机 Android 调试证书以保持旧版可升级。将签名文件离线加密备份，绝不提交。本地重新生成的证书不能覆盖旧版。正式分发前需单独规划签名迁移。
3. 运行单测、Lint 和覆盖升级测试。确认同机已有聊天、记忆和本机服务仍可用，验证备份往返。勿在升级脚本中卸载应用。
4. 检查待公开的源码和 APK，不包含私人剧本、日志、API Key 或签名密钥。只上传主 APK 与校验值，不发布 androidTest 包。
5. 提交并推送代码，执行 `./release.ps1` 准备 APK 和 SHA-256 摘要。审核文件后，仓库维护者可用 `./release.ps1 -Publish` 发布。
6. 应用读取 GitHub 最新正式 Release，标签须为 vX.Y.Z，文件名须为 RPG-Engine-X.Y.Z-beta.apk。草稿和标为 pre-release 的版本不参与检查更新。客户端通过浏览器下载，系统确认签名及更新。请检查新版本能被旧客户端发现。
