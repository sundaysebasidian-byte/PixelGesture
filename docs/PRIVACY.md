# Privacy / 隐私声明

## English

Pixel Gesture runs its gesture engine locally.

- The update controls can contact GitHub to check or download updates. Automatic checks are off by default, run when the app opens or returns to the foreground, and never upload preferences, installed-app lists, gesture events, or sensor data. GitHub receives ordinary connection metadata such as IP address. The operating system confirms installation.
- It does not contain analytics, advertising, telemetry, accounts, or cloud synchronization.
- The gesture engine does not send gesture activity or settings off-device. The local practice pad reuses the recognizer and a binding snapshot, does not send samples, does not execute global actions, and does not store the path.
- Gesture bindings and selected app package names are stored in Android local preferences. An optional explicit preset export writes only the selected document; its contents may be stored by the document provider you choose. The app never uploads a preset itself. Import previews and requires confirmation; master switch, language, accessibility permissions and update state are excluded.
- Its accessibility service creates narrow gesture overlays, optionally receives volume-key events, and requests configured system actions.
- The accessibility service declares `canRetrieveWindowContent=false`; it does not inspect app text, controls, notifications, passwords, or screen content.
- Shake detection uses the device accelerometer only while the master switch and shake gesture are enabled. Sensor samples are not stored.
- The app-launch picker queries launcher activities only to display locally installed apps. The list is cached in memory for the current settings session and is not transmitted.

Uninstalling the app removes its local preferences. Android system logs and backups are controlled by the operating system; the app declares `allowBackup=false`.

## 简体中文

Pixel Gesture 的手势引擎始终在本地运行。

- 更新功能在手动检查、启用打开应用时检查或发起下载后才连接 GitHub。默认不自动检查；不会上传设置、应用列表、手势或传感器数据。GitHub 会收到 IP 地址等常规连接信息。安装由 Android 系统确认。
- 不包含统计、广告、遥测、账号或云同步功能。
- 手势活动及设置不会发送到设备之外。
- 手势绑定与所选应用包名保存在 Android 本地偏好设置中。只有主动选择导出时，配置才会写入你所选的文件，文件由所选文档提供方保存；应用不会自行上传配置。导入前需要确认，总开关、语言、无障碍权限和更新状态不包含在配置内。
- 无障碍服务只建立窄手势热区、按用户选择接收音量键事件，并执行已配置的系统动作。
- 无障碍配置明确声明 `canRetrieveWindowContent=false`，不会检查应用文字、控件、通知、密码或屏幕内容。
- 仅在总开关与摇一摇手势均启用时读取加速度计；传感器数据不会保存。
- 应用选择器只查询本机可启动应用并显示结果，列表仅在当前设置页面会话中保存在内存，不会传输。

卸载应用会删除其本地偏好设置。Android 系统日志与备份由操作系统控制；应用已声明 `allowBackup=false`。
