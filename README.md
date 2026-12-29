![QuestMixer · 在 Quest 3 上为不同应用单独调音量](docs/images/hero.png)

# QuestMixer · 独立音量

**听歌时听不清队友？** 把头显上的网易云音乐调到 10%，保留 Virtual Desktop 的串流音量。戴着头显就能调，游戏里的朋友不用等你切回电脑。

[下载 4.2.2 测试版](https://github.com/kagura-yami/QuestMixer/releases/tag/v4.2.2)　·　[首次使用与权限说明](使用说明.md)　·　[构建与测试](docs/development.md)　·　[反馈问题](https://github.com/kagura-yami/QuestMixer/issues)

> 仅在 **Meta Quest 3** 上验证。需要开发者模式、USB 调试和初次配置。单独安装 APK 不会获得控制其他应用音量的权限。项目独立开发，与 Meta、Virtual Desktop 和示例播放器无隶属关系。

## 戴着头显怎么用

1. **按住半秒。** 同时按住机身音量加减键约 0.5 秒，再一起松开。
2. **拖动滑块。** 小窗按应用显示正在播放或仍保有音轨的播放器。点图标可以静音或恢复，超过两行可以滚动。
3. **移开手柄。** 默认空闲 5 秒后，整个快捷窗口自动关闭。每个应用的音量会保留。

<p align="center"><img src="docs/images/quick.png" width="330" alt="快捷调音小窗，音乐和串流使用两条独立滑块"></p>

| 应用音量 | 设置 |
| --- | --- |
| ![按应用调整音量，示例为音乐 10% 和 VD 100%](docs/images/apps.png) | ![快捷键、开机自启、点按静音和收起时间](docs/images/settings.png) |

上图由头显上的应用控件在测试环境中渲染，使用示例音量。封面为功能示意图。

## 第一次安装

**Windows 快速体验**　从 [Releases](https://github.com/kagura-yami/QuestMixer/releases) 下载并解压 `QuestMixer-4.2.2-Windows.zip`，安装 [Android SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools)，确保终端能运行 `adb`。仅连接目标 Quest 3，在头显内允许这台电脑调试。双击「启动独立音量.cmd」。服务就绪后可以拔线，本次运行无需电脑常驻。

**希望重启后也能独立启动**　先阅读[本机授权步骤](使用说明.md#本机启动与开机自启)。这项可选功能需要额外的系统权限和本机调试授权。已验证本机启动和拔线使用，尚未完成冷启动全流程验证。

**停止服务**　先调低头显总音量，在「独立音量 → 设置 → 更多选项」中选择「恢复全部音量并停止」。如不想下次开机启动，先关掉「开机自启」。

## 使用边界

- 调节范围为 0–100%，只能衰减兼容的媒体与游戏音轨。部分播放器、系统声音或受保护音轨可能不支持。
- Virtual Desktop 在头显端只有一条总控。电脑里的 VRChat、浏览器和其他软件仍由电脑分开调。
- 快捷小窗可以拖动。Quest 决定再次呼出的位置，无法保证记住拖动位置。操作原生窗口可能短暂影响串流中的手柄输入。
- 开启双键呼出后，工具接管机身两颗音量键。关闭这个开关会把按键还给系统。它不需要麦克风权限。
- 使用的部分音频接口和按键设备依赖当前系统实现，系统更新后可能失效。发布包使用 Android 调试签名，适合了解调试权限的用户试用。

## 项目与许可

[应用源码](src/) · [测试](tests/) · [维护脚本](tools/) · [第三方声明](docs/third-party.md)

项目原创代码按 [MIT](LICENSE) 许可发布。第三方库保留各自许可。截图里的应用图标、名称和商标归相应权利人所有。
