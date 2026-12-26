# 安装与配对

[返回首页](../README.md) · [English](#english)

要使用 ABXY 滑动输入、一键横竖切换、自适应设置、赛车模式或纯黑主题，请下载 [2.18.0 预发布版 APK](https://github.com/wondersus/PocketPad/releases/download/v2.18.0/PocketPad-2.18.0.apk) 或 [扫码安装](qr/v2.18.0/PocketPad-2.18.0.apk-QR.png)。蓝牙配对步骤不变。有线模式请先阅读 [Windows USB 指南](../wired/README.md)。新版本安装后，Android 通常不允许直接覆盖安装更低版本。

「设置 → 手柄 → ABXY 滑动输入」默认开启。关闭后需要分别点按各键，不影响十字键换向。

## 在手机上安装

1. 如需 **2.13.0 稳定版**，用 Android 9 或更新的手机打开 [wondersus 的发布页](https://github.com/wondersus/PocketPad/releases/tag/v2.13.0)。在 **Assets** 下点 **PocketPad-2.13.0.apk**，这是可安装的应用。ZIP 是源代码，WAV 是试听文件。
2. 从下载列表打开 APK，核对来源后按 Android 提示安装。如果手机提示文件不安全，先停下核对文件和来源，保留系统安全检查。
3. 开启蓝牙，打开 PocketPad，按提示允许访问附近的设备。手机需要支持蓝牙 HID 设备模式，才能作为手柄使用。

**升级**　包名是 `com.dathaze.pocketpad.local`，可与上游版并存，布局设置各自保存。已装同签名的本分支旧版时，直接打开新版 APK 更新即可。应用不会联网自查版本。[查看数据说明](PRIVACY_POLICY.md)

## 第一次配对

1. 手机点顶部蓝牙状态 → **让电脑发现手机**，在系统弹窗中允许手机可见。
2. Windows 打开蓝牙设置 → **添加设备 → 蓝牙**。电视打开蓝牙配件或游戏手柄配对页面。
3. 选手机的蓝牙名称。确认双方显示的配对码相同后再配对。
4. 如果只显示已配对，手机点 **连接 → 连接已配对设备**，选刚配好的设备。出现「已连接」再打开游戏。

Windows 可按 **Win + R**，输入 `joy.cpl` 回车，选中手柄后点 **属性 → 测试**。逐个按键、转动两根摇杆、分别压下 LT 和 RT，最后松手检查是否回中。

## 遇到问题

| 现象 | 可以先试 |
| --- | --- |
| 电视看不到手机 | 保持电视在配对页，在手机端选「搜索附近设备」。也可在「设备类型」试用「手柄和键盘」或 Fire TV，部分设备仍可能过滤手机。 |
| 换了设备类型后按键不对 | 主机会记住旧的按键格式。只在双方移除这组旧配对，然后重新配对。出现双重输入时检查「键盘映射」是否已关。 |
| Windows 测试有反应，游戏没反应 | 检查游戏是否支持标准手柄。仅支持 XInput 的游戏可能需要额外映射。 |
| 电脑唤醒后没有重连 | 手机点「连接已配对设备」，重新选择电脑。自动重试次数有限，手动断开后会停止。 |
| 按键没有振动 | 先看「手柄 → 音效与振动」的强度，再检查手机的振动设置。Android 13 起，ABXY 和十字键使用模拟实体按键的振动。设置界面本身保持静音且不振动。 |
| 想保持连接，又不想一直亮屏 | 「手柄 → 手感与连接 → 常规」打开「后台保持连接」，关闭「手柄界面常亮」。锁屏后无法点按手柄，系统也可能中止后台连接。 |

## English

For optional ABXY sliding, manual rotation, adaptive settings, Racing mode, Pure Black and experimental USB support, install the [2.18.0 preview APK](https://github.com/wondersus/PocketPad/releases/download/v2.18.0/PocketPad-2.18.0.apk). The Bluetooth instructions below also work in the preview.

1. For the stable build, on an Android 9+ phone with Bluetooth HID Device support, open [the v2.13.0 release](https://github.com/wondersus/PocketPad/releases/tag/v2.13.0) and choose **PocketPad-2.13.0.apk** under **Assets**. Check the source before opening the file. Keep Android’s security checks enabled.
2. Open PocketPad, enable Bluetooth and grant the requested nearby device permissions. Tap the Bluetooth status, then **Make phone visible**.
3. Add the phone from the Bluetooth menu on your PC or TV. Confirm that both pairing codes match. If the connection does not start, tap **Link → Paired devices** and select the host.
4. In Windows, press **Win + R**, enter `joy.cpl` and open **Properties → Test**. Test both sticks, both triggers and the buttons. Games that only support XInput may not respond.
5. If your TV hides phones, try **Find nearby devices** on the phone while the TV is pairing. Under **Device type**, you can also try **Gamepad + keyboard** or **Fire TV**. After a device type change, remove the old pairing on both sides and pair again.

This fork uses `com.dathaze.pocketpad.local` and installs alongside the upstream app. For updates, install a newer signed release of this fork over the previous version. No in-app update check runs.
