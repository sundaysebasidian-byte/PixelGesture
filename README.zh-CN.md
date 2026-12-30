# Pixel Gesture

[English](README.md)

Pixel Gesture 是为 Google Pixel 手机设计的纯本地手势层。它通过 Android 无障碍覆盖层建立窄热区，将边缘、角落、摇一摇及音量键手势映射为系统动作，无需更换启动器。

> Pixel Gesture 是独立项目，与 Google LLC 不存在隶属、赞助或官方认可关系。Google Pixel 与 Android 是 Google LLC 的商标。

## 主要功能

- 左右边缘、底部、顶部两角、摇一摇及音量键共 36 种可配置触发方式
- 12 种动作：返回、主页、最近任务、通知栏、快捷设置、截图、锁屏、电源菜单、相机、打开应用、系统设置或不执行
- 每种手势均可启动任意已安装桌面应用
- 英语/简体中文完整切换，默认英语
- 手势总开关、安全重置、12–40 dp 热区宽度与可选震动反馈
- 进阶设置延迟创建，应用列表在后台加载并缓存
- 本地手势练习，使用已配置的触控手势和灵敏度，不执行系统动作
- 手势本地运行；可选 GitHub 更新检查，无统计、广告或账号，也不读取屏幕内容
- 安全默认仅启用左右向内滑返回

> 0.7.0（Pixel Gesture Next）采用新的应用标识和签名，可与 0.6.x 并存，不会覆盖旧应用或读取它的设置。可以保留旧版、手动重设需要的手势；在 Android 系统的无障碍设置里先关闭旧的 **Pixel Gesture** 服务，再开启 **Pixel Gesture Next**。不需要卸载旧应用，旧设置会保留。之后使用同一签名更新 Next 可保留设置。

## 系统要求

- Android 11 或更高版本（`minSdk 30`）
- 系统允许用户手动启用无障碍服务
- 主要面向 Pixel 手机，其他 Android 设备不保证行为一致

当前工程为稳定兼容性使用 API 33 编译并以 API 33 为目标。Android 17 的最终兼容性必须在真机上验证，因为预览版和不同系统实现可能存在差异。

## 安装 Release

1. 从仓库的 **Releases** 页面下载 APK。
2. 对照 Release 说明验证 APK 的 SHA-256。
3. 0.7.0 需首次安装 Pixel Gesture Next，与旧版并存。后续更新 Next 才覆盖安装，且必须使用同一张签名证书。
4. 打开 Pixel Gesture Next，点击“打开无障碍设置”。
5. 在已安装的无障碍服务中启用 Pixel Gesture。

Android 13 及以上可能限制侧载应用启用无障碍服务。若显示“受限设置”，请进入应用详情，从右上角菜单允许受限设置，再返回启用服务。

## 构建

需要 JDK 17、Android SDK Platform 33 和 Build Tools 33.0.2。

```bash
./gradlew verifyTranslations testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Debug APK 位于 `app/build/outputs/apk/debug/`。仓库生成的 Release APK 默认不签名；任何签名密钥都不应进入项目。

## 隐私与无障碍说明

Pixel Gesture 的无障碍服务仅用于建立窄手势热区、接收用户主动启用的硬件按键事件并执行所配置的系统动作。配置明确设为 `canRetrieveWindowContent=false`。只有独立的更新功能会在用户手动检查、主动开启自动检查或下载更新时连接 GitHub，不上传手势或已安装应用数据。完整说明见[隐私声明](docs/PRIVACY.md)。

## 项目文档

- [发布记录](https://sundaysebasidian-byte.github.io/PixelGesture/) · [更新日志源文件](CHANGELOG.md)
- [架构说明](docs/ARCHITECTURE.md)
- [测试指南](docs/TESTING.md)
- [发布流程](docs/RELEASING.md)
- [商业使用](docs/COMMERCIAL_USE.md)
- [贡献指南](CONTRIBUTING.md)
- [安全政策](SECURITY.md)

## 许可证

Pixel Gesture 使用 GNU GPLv3-only 许可证。许可证允许商业使用，但公开分发修改版本时必须遵守 GPLv3，包括提供对应源代码。详见 [LICENSE](LICENSE)。
