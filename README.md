# 权限总管 · PermHub

Android 上把散落在各个应用里的敏感权限集中到一处开关。面向 ColorOS 17 / Android 16 调过，其他 AOSP 系系统同理可用。

通过 **Shizuku**（adb 身份）或 **Root** 执行系统命令，不需要电脑，不需要 Xposed，不需要改包。

```
按权限视图                          按应用视图
15 组敏感权限 · 已授权 N / 申请 M    点开某个应用 · 逐个拨它的权限
[相机  3 / 12 应用已授权   全关]      [🎥 相机            ●─]
[麦克风 1 / 9 应用已授权   全关]      [🎙 麦克风          ─○]
[位置  5 / 20 应用已授权   全关]      [📍 位置            ●─]
        ...                                  ...
```

## 功能

- **按权限管理**：相机、麦克风、位置、后台定位、通讯录、短信、通话记录、电话与设备信息、日历、照片与视频、存储、通知、运动与健身、身体传感器、附近设备，共 15 组。每组显示申请数与已授权数，右侧「全关」一次性收回该权限下的全部应用。
- **按应用管理**：列出第三方应用及其已开启的敏感权限数，点进去逐项开关，也能一键关掉这个应用的全部敏感权限。
- **特殊权限（appops）**：悬浮窗 / 后台弹出、后台运行、自启动、读取剪贴板。读取真实 `appops` 模式后逐项切换。
- **批量页**：整组全关、全局「关闭所有应用的敏感权限」、切换是否包含系统应用。
- 长按应用行可跳到系统应用信息页。

## 要求

- Android 8.0+（`minSdk 26`，`targetSdk 34`）
- 二者之一：
  - [Shizuku](https://shizuku.rikka.app/) 13+ 且服务已启动，并给本应用授权
  - Magisk / KernelSU 的 `su`

## 使用

1. 安装 APK。
2. 打开，右上角徽章点开 → 「用 Shizuku 授权」，在 Shizuku 弹窗里允许；或用 Root 时点「检测 Root / 重新检测」。
3. 等它读权限表（真机 3–6 秒）。读表期间顶部显示进度。
4. 在「按权限」「按应用」「批量」三个页签里操作。

改动立即生效。`pm revoke` 会让系统结束被改的应用进程，属于正常现象。

## 实现

读写都走与电脑 adb 相同的接口，执行身份来自 Shizuku 的 shell 服务或 `su`。

**读**：一次 `dumpsys package` 全量输出，管道里用 `awk` 只抽每个包的 `runtime permissions:` 段，回传 `pkg|perm|granted` 三元组。若系统改过 dump 格式导致抽不到，自动退化为逐包读取。

```sh
# 实际执行的读取脚本（简化）
LIST=$(pm list packages -3 | sed 's/^package://' | tr '\n' ' ')
dumpsys package | awk -v pkgs="$LIST" '... /^[ \t]*runtime permissions:/ ... print pkg"|"perm"|"granted' 
```

**写**：

```sh
pm grant  --user 0 PKG android.permission.CAMERA
pm revoke --user 0 PKG android.permission.CAMERA     # 多权限组按依赖顺序发，位置先 COARSE 后 FINE
cmd appops set --uid PKG SYSTEM_ALERT_WINDOW allow   # appops 组用 allow / ignore
```

单次开关后只重读被改的那一个包来校正 UI，不整表刷新；批量操作才重读全表。

### 代码结构

| 文件 | 职责 |
| --- | --- |
| `src/.../Shell.java` | 执行层。Shizuku `newProcess` 与 `su -c` 两个后端、超时、流读取、退出码 |
| `src/.../PermDefs.java` | 权限组定义（运行时权限组 / appops 组），组内权限顺序即 grant 顺序 |
| `src/.../Store.java` | 权限表读取、解析、`pm` / `cmd appops` 命令拼装、单包复查 |
| `src/.../MainActivity.java` | 全部界面与交互，纯 framework 手写，无 AndroidX |
| `src/.../UiKit.java` | 颜色、dp、圆角、列表行骨架 |
| `res/` | 应用名与矢量图标 |

界面全部用代码构建，仓库里没有一条布局 XML。

## 构建

需要 JDK 11+、`aapt2` / `apksigner` / `zipalign`（Android build-tools）、Python 3。不依赖 Gradle。

```sh
./scripts/fetch-sdk.sh     # 下载 platform-29 的 android.jar 与 r8(d8)
./scripts/fetch-deps.sh    # 下载 Shizuku 的 api / provider / aidl 并转成 jar
./build.sh                 # 产物：build/PermHub-1.0.apk
```

`build.sh` 首次运行会生成 `keystore.jks`。**升级安装要一直用同一个 keystore**，否则系统会要求先卸载。

可用环境变量覆盖：`ANDROID_JAR`、`R8_JAR`、`BUILD_TOOLS`、`DEST`、`SHIZUKU_VERSION`、`MAVEN_REPO`。

推 tag 或手动触发 `.github/workflows/build.yml` 会在 CI 里构建并上传 APK artifact。

## 已知限制

- ColorOS 自带的「后台弹出界面」「链式启动」「自启动管理」等是厂商私有 appops，不落在 `cmd appops` 里，本应用读不到也改不了，这些得去系统设置里动。
- 只处理运行时权限与少量 appops，不动 install-time 权限，也不处理「仅本次允许」「使用中允许」这类前台状态：开关是二值的，grant 即「始终允许」。
- 工作资料 / 多用户只操作 `--user 0`。
- 未做平板与横屏专门适配。

## 许可

MIT，见 [LICENSE](LICENSE)。依赖 [Shizuku-API](https://github.com/RikkaApps/Shizuku-API)（MIT）。
