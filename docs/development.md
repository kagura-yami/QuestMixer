# QuestMixer 构建与测试

请在仓库根目录操作。运行和授权步骤见[使用说明](../使用说明.md)。

## 构建与测试

在 Windows 上使用 JDK 21、Android SDK Platform 35 和 Build Tools 35.0.0。设置 `ANDROID_HOME`，将 JDK 和 adb 加入 PATH。开发构建默认使用 `%USERPROFILE%\.android\debug.keystore`。如本机未生成该文件，可在 Android Studio 先构建一次调试应用。升级同包名应用时需沿用同一把密钥。请勿上传签名或调试密钥。

```powershell
# 本地逻辑测试，无需头显
powershell.exe -NoProfile -File .\tools\test.ps1

# 只编译 src 下的正式代码，签名验证成功才更新根目录 APK
powershell.exe -NoProfile -File .\build.ps1

# 连接已授权的 Quest，测试离屏拖动、设置、保存和超时
powershell.exe -NoProfile -File .\tools\test.ps1 -Device
```

离屏测试使用独立测试目录和模拟音量，不修改用户设置。测试还会延迟回复，检查连续拖动时只发送最新试听值，松手后仍能提交最终值，以及按下时失去焦点能否恢复计时。

运行 `powershell.exe -NoProfile -File .\tools\test.ps1 -Device -Popup` 会额外检查设备上的 APK 是否和本地一致，通过匿名管道模拟双键，在头显中实际呼出一次小窗。单键调节只记录在测试进程内。运行前请解锁头显，确保 USB 调试可用，保持手柄指向空处。脚本会检查小窗出现后任务和输入区域是否均被移除。

## 快捷窗口

- [QuickMixer](../src/QuickMixer.java) 与设置页使用独立任务。双键呼出只打开一个小窗，重复呼出延长超时。应用不请求跨应用悬浮权限，也不轮询其他窗口或切换 VD 焦点。
- 本机默认尺寸为 330 × 115 像素。应用通过 `AttachedSurfaceControl.setTouchableRegion` 限制内容点击区。两行均可操作且图标静音开启时，图标和滑块共占 31,050 平方像素。旧版整窗为 84,175 平方像素。此测量不含系统拖动条、边框和关闭按钮，也不能代表 Quest 手柄射线的全部命中范围。
- [Mixer](../src/Mixer.java) 在空闲时调用 `finishAndRemoveTask()`。这台 Quest 上只隐藏内容或把窗口标为非活动仍会留下可聚焦的系统边框。不要用 Activity 的停止回调代替整窗关闭检查。
- 清单向系统请求右上方，实际位置由 Quest 决定。完整关闭后无法保证记住用户拖动的位置。[Meta VR Layout 的锚点](https://developers.meta.com/vr/documentation/android-apps/meta-vr-layout-anchors/)描述附加窗口相对本应用主窗口的摆放。

## 性能复测

```powershell
powershell.exe -NoProfile -File .\tools\measure-idle.ps1 -Seconds 20
```

保持同一组应用、播放状态和前台窗口，采样时不要开关小窗。脚本只读本机调音辅助进程的计数器。ReadCalls 是读取系统调用次数，ReadBytes 是被读取的字节数，两者都包含缓存和管道读。CPU 按单核计算，辅助进程和已退出子进程分开显示。短采样易波动，不能据此推算整机帧率。

### 4.2.2 实机复测

同一台 Quest 3，VD 和 B 站均在播放，调音窗口已关闭。各采样一次，时长约 24 秒。

| 辅助进程计数器 | 4.2.1 | 4.2.2 |
| --- | ---: | ---: |
| 读取调用 | 54 | 0 |
| 读取字节 | 486 | 0 |
| CPU 占单核 | 0.12% | 0.04% |

文件通知到达时立即读取请求。定时补查时先看修改时间，跳过长期未变化的内容。文件属性检查与系统音轨查询仍在运行。计数器为零只说明本次采样未记录到读取调用。CPU 差异很小，受采样精度和系统负载影响。

### 4.0 实机复测

在这台 Quest 3 上，B 站处于前台，VD 和网易云持续播放。移除旧的焦点检测前后分别采样约 20 秒。第二次采样时 B 站也有活动音轨，因此这组数据用于排查后台开销，不能当作严格的同负载基准。

| 指标 | 移除前 | 移除后 |
| --- | ---: | ---: |
| 辅助进程读取调用 | 6,561 | 46 |
| 辅助进程读取字节 | 19,662,360 | 437 |
| 已退出子进程 CPU 占单核 | 约 2.24% | 0% |

离屏回归测试另外模拟了 1,000 次仅音量数值变化的响应，布局检查由 3.9 的 1,000 次减少到 0 次。应用增减仍会触发布局更新。

## 运行原理

- [Bridge](../src/Bridge.java) 识别可调音轨，保存各应用的目标音量。它监听命令和按键设置文件变化，并定时补查，避免丢失通知。音轨发现保持原刷新间隔。
- [MixSchedule](../src/MixSchedule.java) 合并连续拖动的设置写入。界面等上一次试听请求返回后再发最新值，松手时直接提交最终值。拖动意外中断时，450 毫秒后补存最后一个已收到的值。
- [Console](../src/Console.java) 复用已有的音量行。只有应用列表变化时才重新测量音量行。音量键监听通过阻塞等待和退出管道工作，空闲时无需定时唤醒按键线程。
- 启动辅助进程只使用头显的本机调试服务，调试身份保存在应用私有目录。不要把密钥、调试授权或头显用户数据放进项目备份。
- [AfterBoot](../src/AfterBoot.java) 监听开机完成，由短时服务 [StartMixer](../src/StartMixer.java) 等待 Wi-Fi 最多 63 秒。若辅助进程已经响应，不启动第二份。未开启旧版调试端口时，[WirelessStart](../src/WirelessStart.java) 使用系统无线调试和应用已有的授权身份，经本机地址连接。它只在自己开启调试时负责关闭，不确认系统弹窗。启动器完成即退出。
- 独立启动功能需单独授予 `android.permission.WRITE_SECURE_SETTINGS`。该权限范围较广，仅用于按需切换无线调试。只想撤销这项授权时运行 `adb -d shell pm revoke --user 0 local.questmixer android.permission.WRITE_SECURE_SETTINGS`。撤销后原有 USB 备用脚本仍可用。卸载会删除本机调试身份，重新安装 APK 不能直接恢复免 USB 启动。

