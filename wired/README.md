# PocketPad USB · Windows x64 实验版

用一根支持数据传输的 USB 线，把安卓手机的手柄输入送到 Windows。手机负责触控，电脑上的接收器负责把输入传给一个虚拟 Xbox 360 手柄。接收器需要一直运行。

**普通安卓应用不能单靠数据线让这台手机直接变成 USB 手柄。** 这个方案需要 USB 调试和电脑端组件。电视、主机和 Mac 不能直接使用 Windows 接收器。只想在手机上装一个应用时，请继续使用蓝牙。

## 使用前先看

- Windows 手柄模式依赖 **ViGEmBus**。作者已[停止维护该驱动](https://docs.nefarius.at/projects/ViGEm/End-of-Life/)。如果不希望安装已停更的系统驱动，请使用蓝牙，或只做下面的数据测试。接收器不会自动下载安装驱动。
- USB 调试会授予电脑超出手柄输入范围的设备访问能力。只授权你自己的可信电脑。不使用时可以关闭 USB 调试，并在开发者选项里撤销调试授权。
- 当前版本通过数据线发送按键、方向与六根模拟轴的数据。键盘映射只用于蓝牙。没有游戏振动回传。Windows 驱动联机和游戏兼容性仍需实机确认。

## 第一次使用

1. 在手机安装本分支的 **PocketPad 2.17.0**。在电脑将 **PocketPad-USB-2.17.0-Windows-x64.zip** 完整解压到新文件夹，保留其中的 `PocketPad-USB.exe` 和 `ViGEmClient.dll`。
2. 从 [Google 官方页面](https://developer.android.com/tools/releases/platform-tools) 下载 Windows 版 SDK Platform-Tools。解压后，将整个 `platform-tools` 文件夹放在 `PocketPad-USB.exe` 旁边。这是电脑和手机通过 USB 调试通信使用的 ADB 工具。电脑已能运行 `adb` 时可跳过。
3. 先按下方说明测试数据。若你已了解驱动停更情况、希望让游戏识别虚拟手柄并且电脑尚未安装驱动，请从 [ViGEmBus 官方发布页](https://github.com/nefarius/ViGEmBus/releases/tag/v1.22.0) 查看驱动和安装说明。接收器里附带的是客户端库，系统驱动需要另行安装。
4. 手机打开「设置 → 关于手机」，连续点七次「版本号」开启开发者选项，再到开发者选项开启「USB 调试」。各品牌菜单位置可能不同。请用能传数据的线接到电脑，核对调试授权提示。一次只连接一台安卓设备。
5. 打开 PocketPad → 齿轮 → **连接 → USB 有线连接 → 启用 USB**。手机显示「等待接收器」后，双击电脑上的 **PocketPad-USB.exe**。出现「USB · 已连接」后，保持窗口和手机手柄界面开启。
6. 在 Windows 按 **Win + R**，输入 `joy.cpl`，回车。选中虚拟手柄，打开「属性 → 测试」，转动左右摇杆、按下按键再松开。游戏是否能收到输入取决于游戏和系统配置。

## 先测数据，不安装虚拟手柄驱动

先完成上面第 1、2、4 步，并在手机开启「USB 有线连接」。双击解压目录的 **Test-USB.cmd**。如果能看到按键和摇杆数值随手指变化，说明数据已经通过 USB 到达电脑。手机会显示「USB · 输入测试」。测试模式不会向游戏发送按键。

## 退出与排查

- 按 **Ctrl + C** 关闭接收器。在手机上点顶部 USB 状态 → **切回蓝牙**。选择 USB 时蓝牙手柄输出暂停，两条连接不会同时发送。
- 拔线、锁屏或切到后台会中止传输。接收器遇到断线或超过 1.25 秒收不到完整数据时会释放手柄。重新打开手机手柄界面，再启动接收器即可。
- 没有找到手机时，确认 USB 调试已获授权、线材可传数据，并检查 [手机厂商的 Windows USB 驱动](https://developer.android.com/studio/run/oem-usb)。
- 测试模式正常、手柄模式失败时，请检查 Windows 是 x64 版、客户端文件没有缺失，并确认 ViGEmBus 已安装。不要从不明下载站补 DLL。

## 开发与许可

在本目录使用 Go 1.22 或更高版本运行 `go test ./...`。在 macOS 或 Linux 下可用以下命令生成 Windows 接收器。

```sh
GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -o PocketPad-USB.exe .
```

Windows 虚拟手柄模式使用 [ViGEmClient](https://github.com/nefarius/ViGEmClient) 的 x64 原生库，发行压缩包从 [Nefarius.ViGEm.Client 1.21.256](https://www.nuget.org/packages/Nefarius.ViGEm.Client/1.21.256) 提取，随包保留上游 MIT 许可。程序不会修改系统驱动或下载文件。可在有 ADB 的电脑上运行 `go run . -test` 只接收数据。

手机只在选择 USB 且应用处于前台时打开本机套接字。接收器通过 `adb -d` 选择 USB 传输，连接后立即移除临时端口转发。建立会话时双方交换 8 字节标识，之后每帧 9 字节，与 Android 端 GamepadState 的原始按键、方向、双摇杆和扳机排列一致。空闲时约每 250 毫秒重发当前状态。
