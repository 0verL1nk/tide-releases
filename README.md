# Tide Android · 构建验证

本分支只验证 Android 客户端的通用构建与合成数据测试。正式安装包见 [Releases](https://github.com/0verL1nk/tide-releases/releases)。请勿将本分支产物用于真实账户。

## 范围

- 客户端使用 Kotlin 与 Jetpack Compose，使用独立的应用 ID 和本次绘制的测试图标、空状态占位图。无预设服务地址，无联网或安装权限，不提供在线更新。
- 四项 JVM 测试覆盖同一报表的不同观察日、同日对照、修订去重与旧账户保留、舍入项目分类及盈亏日期匹配。测试使用虚构数据。
- 仅在本仓库 android-build 分支收到推送时执行。标准 Linux runner 校验文件清单，运行测试并编译 debug APK。无凭据注入、跨作业缓存、APK 上传或发布步骤。
- 本分支不提供后端、生产配置、正式签名、真机或升级验收。测试结果不能作为正式发行证明。

## 本地复核

使用 JDK 17、Android SDK 35 与 Gradle 8.11.1，从仓库根目录执行

```sh
sha256sum --strict -c SOURCE.sha256
cd android
gradle --no-daemon --no-build-cache testDebugUnitTest assembleDebug
```

## 来源与许可

由 Tide Android 客户端筛选的独立构建快照。当前公开提交和 SOURCE.sha256 标识本次快照。清单包含除清单自身以外的每个版本化文件。构建中打印的 APK 摘要只对应当次临时调试签名。

本分支未另行授予开源许可证。第三方依赖的权利归各自权利人，适用各自许可。
