# 权限与本地数据

适用于 [wondersus/PocketPad](https://github.com/wondersus/PocketPad) 2.13.0 至 2.17.0，包名为 `com.dathaze.pocketpad.local`。[English](#english)

- **蓝牙与附近设备** 用于发现、配对和连接。操作手柄时，手机将按键、方向和摇杆等输入通过蓝牙发送至所连接的设备。启用键盘映射后也可发送相应的按键事件。请核对配对码，只连接你信任的设备。
- **保存的设置** 包括布局、手感、语言、主题、反馈偏好和上次成功连接的设备标识。应用在手机上保存这些信息以便下次使用。系统另行管理蓝牙配对记录。
- **可选图片和 USB** 只有选择照片背景时才需要从系统选择器打开指定图片。若通过 USB 连接支持的外部手柄，Android 可能会请求访问该 USB 设备。
- **振动与后台运行** 用于本地触觉反馈和保持蓝牙连接。手柄音效使用打包的音频文件，无需麦克风。
- **USB 有线模式（2.14.0 起）** 手动开启后通过本机套接字向已授权的 ADB 连接发送手柄输入。接收器使用 USB 数据线，测试模式会把输入数值显示在电脑上。退出应用界面时停止传输。USB 调试权限比手柄权限范围更广，只授权可信电脑。
- **网络** 正式安装包没有声明互联网权限。此版本没有应用内更新检查。用浏览器访问 GitHub 或使用系统相册中的云端照片时，网络访问由相应服务处理。

在系统应用设置里清除应用数据会重置本地配置。要移除蓝牙配对，请在系统蓝牙设置中单独取消配对。

## English

This notice covers the signed wondersus build of PocketPad 2.13.0 through 2.17.0.

- Bluetooth permissions allow discovery, pairing and delivery of controller reports to the connected host. Optional keyboard mapping sends corresponding key events. Pair only with devices you trust.
- The phone stores preferences, layouts, tuning, appearance, language, feedback settings and the last successful host identifier. Android manages Bluetooth bonds separately.
- A custom background uses a picture you select through the system picker. Optional USB controller support may prompt for access to the attached device.
- Vibration provides local feedback. A foreground service helps maintain Bluetooth connections. Sounds are bundled in the app and require no microphone.
- Optional USB mode, introduced in 2.14.0, sends controller input through a local socket via ADB. Test mode displays values in the receiver console. Leaving the app ends the stream. USB debugging grants broader access than gamepad input. Authorize only a trusted computer.
- The release APK declares no Internet permission and performs no in-app update check. Your browser or photo provider may use the network separately.

Clearing app data resets local preferences. To remove Bluetooth bonds, forget the device in system Bluetooth settings.
