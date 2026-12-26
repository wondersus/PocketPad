# PocketPad

**简体中文**　·　[English](README.en.md)　·　[原项目 Dathaze20/PocketPad](https://github.com/Dathaze20/PocketPad)

用两根拇指在安卓手机上控制电脑或电视上的游戏。PocketPad 通过蓝牙直接发送手柄输入。接收设备支持标准蓝牙手柄时，不用装电脑端程序，也不用连同一个 Wi-Fi。

**[下载稳定版 · 2.13.0](https://github.com/wondersus/PocketPad/releases/download/v2.13.0/PocketPad-2.13.0.apk)**　｜　[安装与配对](docs/INSTALL.md)　｜　[试听手柄音效](https://github.com/wondersus/PocketPad/releases/download/v2.13.0/PocketPad-2.13.0-clicks.wav)　｜　[发行说明](https://github.com/wondersus/PocketPad/releases/tag/v2.13.0)

**[2.18.0 预发布版](https://github.com/wondersus/PocketPad/releases/tag/v2.18.0)**　·　[下载新版 APK](https://github.com/wondersus/PocketPad/releases/download/v2.18.0/PocketPad-2.18.0.apk)　·　[Windows x64 接收器](https://github.com/wondersus/PocketPad/releases/download/v2.18.0/PocketPad-USB-2.18.0-Windows-x64.zip)　·　[有线连接指南](wired/README.md)

![PocketPad 横屏实机截图。两根摇杆错位排列，左右肩键位于顶部，右侧是彩色 ABXY 按键。](docs/screenshots/rotate-pad-zh.png)

> **这是 wondersus 维护的独立分支。** 基于 [Dathaze20 的 PocketPad 2.10.0](https://github.com/Dathaze20/PocketPad/tree/ea58a160fd25a83b40d2ed605568e90c37d38963) 开发。2.11.0 到 2.18.0 是本分支的版本号。安装包使用独立签名，可与原版共存。

## 2.18.0 预览

**拉满后，回推就能减力。** 在「手柄 → 手感与连接 → 扳机」打开赛车模式。按住 LT 或 RT 下拉，键帽下方的短条会显示力度。即使拇指滑过满力位置，也能从当前位置往上推，松手立即归零。

![赛车模式下 LT 接近半程，RT 保持松开](docs/screenshots/trigger-pressure.png)

**握稳一点，转向更准。** 扳机行程会根据按钮大小和屏幕边缘的空间调整。保持油门时会过滤细小的手抖。十字键在两个方向的分界处更稳定，摇杆在相邻刻度之间也更少来回跳。触屏射击布局下，按住开火或瞄准时向上滑动，仍保持按下。

**从 A 滑到 B，不用先抬手。** 在右侧四个键之间滑动，经过哪个就按下哪个。也可以从空白处滑进来。滑到中间的空隙或抬手就松开。想同时按两个键，用两根手指各按一个。

**想只用点按？** 打开「设置 → 手柄」，关闭 **ABXY 滑动输入**。这个开关默认开启，改完立即生效，下次启动会记住。关闭后从 A 滑到 B 不会按下 B，十字键仍能滑动换向。

**按下和换向有短振。** ABXY 按下、滑入新键和十字键换向都有反馈，按住不连振。可以在「手柄 → 音效与振动」调整或关闭振动，滑动输入和音效不受影响。

![手柄设置中的 ABXY 滑动输入开关，下方可以调节音效与振动](docs/screenshots/slide-buttons-zh.png)

**点一下切换横竖屏**　新启动默认横屏。点顶部连接状态旁的旋转键切到竖屏，再点一次切回。手机关闭自动旋转也可以用，应用不会修改系统开关。临时切到其他应用再回来，保留当前方向。

**在设置里也能切换**　点设置顶部的旋转键，或者进入「手柄 → 手感与连接 → 常规」开关「竖屏握持」。切换时保留当前分类。宽窗口用左侧分类栏，窄窗口用底部导航，选项根据安全区域和字号换行或分列。分屏和部分大屏设备可能由系统决定方向，界面会按实际窗口排版。

<p align="center">
  <img src="docs/screenshots/rotate-landscape-zh.png" width="68%" alt="横屏设置，顶部可切到竖屏">
  <img src="docs/screenshots/rotate-portrait-zh.png" width="21%" alt="竖屏设置，底部切换分类">
</p>

**下拉控制油门和刹车**　点齿轮，进入「手柄 → 手感与连接 → 扳机」，打开 **赛车模式**。按住 LT 或 RT，下拉越远力度越大，往回推就减力。起步和接近满油门时更容易微调。两指可以同时控制油门和刹车。

键帽只会轻轻下沉，看键名下方的短条就知道当前力度。松手时输入立即归零，键帽随后回弹。首次安装默认点按即满力，升级会沿用原来的开关。触屏射击布局始终点按开火。

**竖屏握持**　六套默认布局把常用按键集中在下方，为底部手势留出空隙。已保存的自定义位置继续生效。

<p align="center">
  <img src="docs/screenshots/portrait-trigger.png" width="202" alt="纯黑主题的竖屏手柄，右扳机拉到约一半">
  <a href="https://github.com/wondersus/PocketPad/releases/download/v2.18.0/PocketPad-2.18.0.apk"><img src="docs/qr/v2.18.0/PocketPad-2.18.0.apk-QR.png" width="196" alt="扫码下载 PocketPad 2.18.0 安卓安装包"></a>
</p>

[安卓安装包二维码](docs/qr/v2.18.0/PocketPad-2.18.0.apk-QR.png) · [Windows 接收器二维码](docs/qr/v2.18.0/PocketPad-USB-2.18.0-Windows-x64.zip-QR.png) · [发行页二维码](docs/qr/v2.18.0/PocketPad-2.18.0-Release-QR.png) · [源码二维码](docs/qr/v2.18.0/PocketPad-2.18.0-Source-QR.png)

## 纯黑主题与有线连接

**纯黑主题**　打开「齿轮 → 外观 → 主题色 → 纯黑」。手柄背景为 `#000000`，按键、摇杆和图标使用黑白灰。切换回其他主题时，原先的背景选择会恢复。只想换主题，安装 APK 就够了。

![安卓设备渲染的纯黑虚拟手柄，灰色摇杆与白色按键文字](docs/screenshots/pure-black.png)

**USB 有线连接（实验功能）**　打开「连接 → USB 有线连接」。Windows x64 需要接收器、ADB 和 ViGEmBus 虚拟手柄驱动。驱动已[停止维护](https://docs.nefarius.at/projects/ViGEm/End-of-Life/)，使用蓝牙可免装这些组件。可先运行接收器压缩包中的 `Test-USB.cmd`，仅检查数据传输，无需安装虚拟手柄驱动。仅在可信电脑上授权 USB 调试。

## 先转一圈摇杆

手指按在摇杆中央，推到半程，再慢慢画一个圆。转过约 30°，手机就会发出一声轻轻的「咔」。慢转一圈能听到 12 格，转得快时会略过太密的声音。手指回到中心，下一次推动会从新的方向开始计算。

这组声音的节奏来自 [iPod classic 点按轮](https://cdsassets.apple.com/live/6GJYWVAV/user/ma1195_ipod_classic_160gb_user_guide.pdf#page=9) 的操作体验。三种声音都是为本分支合成的短音效。按键清脆，换向和转动更轻，扳机压到底或摇杆碰到外沿时更沉一些。

**声音和振动可以分开调。** 喜欢转动的声音，又不想手指一直被震动打断，可以保留音效，只在需要时打开限位振动。转动摇杆不会每格都振。进入齿轮菜单、拖动滑杆或编辑布局，声音和振动都会停下。

| 手柄设置 | 音效与振动 |
| --- | --- |
| ![中文手柄设置，含手感、布局与按键位置](docs/screenshots/settings.png) | ![音效和振动各有四档，限位振动可以单独关闭](docs/screenshots/feedback.png) |

## 第一次连接电脑

需要 **Android 9 或更高版本**，手机系统还要开放蓝牙 HID 设备功能，也就是允许手机充当外接输入设备。电脑或电视需要支持蓝牙手柄。

1. 在手机上安装上面的 APK，打开蓝牙和 PocketPad，按提示允许访问「附近的设备」。
2. 点顶部的蓝牙状态，选 **让电脑发现手机**。电脑打开蓝牙设置，添加设备并选择手机，核对两边的配对码。
3. 手机显示「已连接」后，在 Windows 按 **Win + R**，输入 `joy.cpl`，按回车。选中手柄，打开 **属性 → 测试**，试试两根摇杆和左右扳机。

已经配对过的设备，可以从 **连接 → 连接已配对设备** 直接选择。[查看电视配对、断线恢复和常见问题](docs/INSTALL.md)

## 按你的握法调整

| 想解决的问题 | 去哪里调 |
| --- | --- |
| 拇指放松时角色还在走 | **手柄 → 手感与连接 → 左摇杆**，稍微调大中心死区。死区就是中心附近忽略微小移动的范围，默认 8%。 |
| 右摇杆瞄准容易过头 | 在 **右摇杆** 单独降低灵敏度，或调高响应曲线，让小幅移动更细腻。左摇杆保持原样。 |
| 赛车起步时油门太猛 | 在 **扳机** 打开赛车模式，按住后向下滑动逐渐加力。普通模式点按到底，往上滑动减力。 |
| 按不到肩键，或者常碰错按钮 | 打开 **手柄布局** 预览六种布局，再到 **调整按键位置和大小** 拖动、缩放并保存。 |
| 夜里想用深色，白天想用浅色 | 在 **外观** 选择主题色和四种纯色背景，按住预览看整块手柄的效果。也可选自己的图片。 |
| 想切换中文或英语 | 点设置顶部的 **中 / EN**，选择简体中文、English 或跟随系统。切换后会回到当前设置页。 |

六种布局包括 Xbox、PlayStation、SNES、NES、Game Boy 和触屏射击。设置采用大字号和分区导航。横竖屏都会根据 Android 提供的摄像头挖孔区域调整边距。

## 蓝牙与兼容性

- **标准手柄模式** 默认只提供游戏手柄。双摇杆与 LT、RT 共用六个独立模拟轴，两只扳机可以同时按下。另有「手柄和键盘」与 Fire TV 模式可试。
- **断开后重连** 只记住上次成功连接的设备。意外断开时最多重试 7 次，间隔逐渐拉长。主动断开后会停止重试。
- **锁屏与常亮** 可以分别控制。后台连接会尝试在锁屏时维持蓝牙，解锁后才能继续触控。手机的省电策略可能中断连接。
- **Xbox 布局** 描述的是按键位置。手机使用标准蓝牙 HID 协议，只接受微软 XInput 输入的游戏可能不响应。部分电视也会过滤手机。
- **振动由手机触控触发。** Android 13 及以上版本为 ABXY 和十字键模拟实体按键的振动。其他普通按键和较早的安卓版本受系统触摸反馈设置影响。当前版本不接收游戏传回的震动指令。

## 这个分支改了什么

| 分支版本 | 主要变化 |
| --- | --- |
| 2.11.0 | 新增标准手柄模式与断线重试，调整多指输入、摇杆曲线和扳机行程，加入后台连接选项。 |
| 2.12.0 | 重做触控界面和大字设置，加入纯色主题、布局预览和挖孔屏避让。 |
| 2.13.0 | 加入中英切换、独立音量和振动强度、转动摇杆的分格声与限位反馈，优化设置切页动画。 |
| 2.14.0 预览 | 第七套主题「纯黑」，新增独立于蓝牙的 USB 传输和 Windows x64 接收器。 |
| 2.15.0 预览 | 赛车模式支持渐进式下拉、力度指示与回弹，六套竖屏布局的主要按键移到下方。 |
| 2.16.0 预览 | 顶部一键切换横竖屏，设置页按屏幕、挖孔与字号调整导航和分列。 |
| 2.17.0 预览 | 加入 ABXY 滑动输入开关，滑入新键、按下十字键和换方向时提供短振。 |
| 2.18.0 预览 | 优化 LT / RT 回推、快速轻拉和双指操作，减少摇杆和十字键抖动。 |

### 验证范围

**2.18.0 预览**　调试版和正式版各通过 565 项单元测试。Android 13 真机通过 14 项操作与布局测试和 1 项 USB 传输测试。左右扳机沿相同轨迹拉过满力位置再回推 30 像素，2.17.0 仍为 255，新版降到 243。松手均归零。数值来自 USB 输入监测，未测本版蓝牙端到端延迟及 Windows 游戏表现。

**2.17.0 预览**　调试版和正式版各通过 553 项单元测试，Android 13 真机通过 12 项设备测试。验证了横竖屏滑入、快速划过、双指换键、切回点按和重启保留开关。正式版另核对了 A 滑到 B 的两种开关状态，以及 ABXY 和十字键的振动记录。未在 Windows 游戏中实测本次改动。

**2.16.0 预览**　调试版和正式版各通过 549 项单元测试。Android 13 真机通过 9 项设备测试，验证横屏启动、两个旋转入口、切屏保留设置页、界面重建时恢复方向、六套布局预览、横竖屏多指输入和纯黑主题。另用中英文界面实测「竖屏握持」开关。测试手机的系统自动旋转处于开启状态，测试前后系统设置保持不变。

**2.15.0 预览**　调试版和正式版各通过 548 项单元测试。Android 13 手机上通过 8 项设备测试，覆盖双扳机独立操作、横竖屏五指输入、切回前台、纯黑主题、六套竖屏布局在七种窗口尺寸下的按键位置与 USB 数据传输。另用正式版在手机上模拟下拉，Mac 经 USB 收到左右扳机由 0 加至 255、回推减力和松手归零的数值。

**2.14.0 预览**　调试版和正式版各通过 546 项单元测试。Android 13 真机验证了六种布局的灰阶像素。通过实体 USB 线连接 Mac，运行两轮自动测试，核对按键、方向、摇杆、扳机、松手与重新接入。接收器的 8 项测试通过。尚未实测 Windows 虚拟驱动及游戏输入。

**2.13.0 稳定版**　调试版和正式版均通过同一组 **541 项单元测试**。在一部 Android 13 手机上通过 **3 项设备测试**，覆盖横竖屏五指操作、双摇杆同时旋转和后台恢复。另在正式版上核对了两根摇杆各转一圈的播放记录，以及设置页静音、振动开关和语言切换。

尚未在 Windows 和电视上逐款验证游戏，也没有测量端到端延迟或续航。连接真实主机后的断线重连、锁屏保持效果仍需按机型验证。

## 从源码构建

使用 JDK 17 和 Android SDK 36。仓库附带 Gradle 8.14.3。在项目根目录运行以下命令即可测试并构建调试版。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Windows 用 `gradlew.bat` 替换 `./gradlew`。输出文件在 `app/build/outputs/apk/debug/app-debug.apk`。调试版另有包名，正式版签名密钥不随源码分发。

| 代码入口 | 内容 |
| --- | --- |
| [蓝牙手柄](app/src/main/java/com/dathaze/pocketpad/hid) | 设备类型、输入报告、发送队列和重连策略 |
| [触控与界面](app/src/main/java/com/dathaze/pocketpad/ui) | 摇杆、扳机、绘制、布局、设置与反馈 |
| [三种音效](app/src/main/res/raw) | 48 kHz 单声道 WAV，时长 14 至 30 毫秒 |
| [单元测试](app/src/test) · [设备测试](app/src/androidTest) | 输入边界、映射、多指操作和后台恢复 |
| [USB 传输](app/src/main/java/com/dathaze/pocketpad/usb/UsbGamepad.kt) · [电脑接收器](wired) | 有线连接、心跳、按键释放与 Xbox 360 输入映射 |

## 来源与许可

感谢 [Dathaze20/PocketPad](https://github.com/Dathaze20/PocketPad) 提供原始项目。源码沿用 [MIT 许可](LICENSE)。界面设计参考 [Material 3 Expressive](https://design.google/library/expressive-material-design-google-research)。西文和数字使用 [Google Sans](https://github.com/googlefonts/googlesans) 字形子集，随包保留 [SIL OFL 1.1 许可](app/src/main/assets/licenses/GoogleSans-OFL.txt)。中文沿用手机系统字体。

本分支安装包不申请互联网权限，更新通过 [GitHub Releases](https://github.com/wondersus/PocketPad/releases) 手动下载。[查看权限和本地数据说明](docs/PRIVACY_POLICY.md)
