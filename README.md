# DSH Mobile

**[DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness)（DSH）的单文件 Android 打包**：安装、点图标、直接用。

不需要电脑、不需要 Termux、不需要 root、不需要导入 rootfs、不需要粘贴 token —— 运行时（Debian + Node.js + DSH 本体）全部在 APK 里。

![DSH Mobile 在手机上运行](docs/images/screenshot-home.png)

---

## 这是什么

官方 DSH 运行时支持 Linux x64/arm64、macOS、Windows，**没有 Android**。本项目用一条「免 root 的 Linux 用户空间」路线把 DSH 原样搬到手机上：

```
APK（assets 里塞着 Debian rootfs + Node 24 + DSH 的 npm 部署）
  └─ 首次启动：解压到 App 私有目录（5.0 起约 1.1 GB）
       └─ proot（用户态 chroot/ptrace，无需 root、无需内核支持）
            └─ Debian 13 (trixie, aarch64, glibc) → Node.js 24 → DSH web server (127.0.0.1:3080)
                 └─ App 内置 WebView 直接打开
```

官方 DSH 的目标平台里 **Linux arm64 + glibc 是支持的**，而 Android 自带的 Bionic libc 不兼容（sharp、node-pty、native/system 等原生模块都会崩）。所以套一层 Debian 就等于把「Android」伪装成了「官方支持的 linux-arm64」——这是整条路线能成立的关键。

## 当前版本：B-1.1.9

| 项目 | 内容 |
| --- | --- |
| 版本 | **B-1.1.9**（versionCode 35） |
| 内置 Harness | **0.2.2-rc.1** |
| 运行时 | proot + Debian 13.7 (trixie, aarch64) + Node.js 24.18.0 |
| 预装工具 | 884 个 Debian 包：ripgrep / jq / tree / ffmpeg / ImageMagick 7 / pandoc / tesseract / poppler / ghostscript / sqlite3 / LibreOffice 25.2 / Python 3.13 全库 / gcc & binutils / adb |
| 安装包 | **约 1.0 GB**（1,058,757,516 字节，GitHub 上拆成 12 卷） |
| 解压后占用 | 约 5 GB（包体 + 解压后合计约 6 GB） |
| 架构要求 | arm64-v8a，Android 8.0 及以上，约 6 GB 空闲空间 |
| SHA-256 | `82BDA79B7B38CFEB69262AB8C0E2324996B5AA0A255B9AB0C3949AC1DB8BA1AB` |

## 更新历史

### B-1.1.9（2026-12-29）

- **弹窗全部重做**：首次使用引导、缺密钥提醒、插件推荐 / 勾选清单、教程统一为贴合 DSH 深色界面的圆角卡片（90% 屏宽、标题 / 正文 / 说明分级、主次按钮样式、深色蒙版）。
- **教程弹窗**：标题与「我知道了」按钮固定可见，正文 + 6 张步骤图在中间滚动；步骤图加圆角描边。
- **插件清单**：每个插件独立卡片（加粗名称 + 灰字说明），整条可点，勾选框蓝色。
- **缺密钥检测**：读 `$DSH_HOME/.credentials.yaml`；已配置自动跳过第一次提问；未配置弹「还没填 API 密钥」，可点「现在去填」尝试跳到 设置 → 模型。
- **手机插件适配**：插件推荐统一改为 npm 包名源（走大陆镜像，GitHub 源在手机网络常失败）、版本对齐手机内置 DSH、去掉 Windows 专用的 `dsh-updater-plugin`。
- **正在操作浮窗**：DSH 运行时左下角出现小鲸鱼娘浮窗「DeepSeek 正在操作」+ 蓝色「中止操作」按钮，点击直接中止当前生成。
- **修复**：不再出现「不，我不需要」后的第二个弹窗被吞掉的问题。
- 版本 B-1.1.9 / versionCode 35。

### B-1.1.4 ~ B-1.1.8（2026-12-03 ~ 12-29）

- **安全脱敏**：清空 rootfs 里内置的 `.credentials.yaml`（旧版曾带一个 `DEEPSEEK_API_KEY` 和浏览器会话 grant），APK 不再包含任何密钥或账号凭据。
- **手机人格预置**：三处 `AGENTS.md` 写入「你是这台手机」硬规则——第一轮只跑 `dshphone info`，不再 adb/getprop/skill_search 摸底（实测 8 秒完成，旧版 1 分 46 秒）；`dsh-phone` 技能 + `PHONE.md` + `dshphone info / apps / open / stop / kill / status / watermark / dual / a11y / docs / doc`。
- **热补丁**：`$DSH_HOME/.dsh-mobile-patch` 覆盖 + `POST /docs` + `dshphone doc`，改人格 / 技能 / 文档不用重装 APK。
- **首次使用教程**：6 张步骤图 + 文字教程（仅显示一次；控制台「密钥 API 使用教程」可再看，「重置新手引导」可重来）。
- **插件推荐弹窗**：第一次对话后询问是否需要插件 → 勾选清单 → 登记安装请求，由 DSH 走「插件 → 添加插件」官方入口安装。
- **密钥检测与引导**（B-1.1.8）：已配置密钥不再弹首次提问；未配置弹「还没填 API 密钥」+「现在去填（打开设置页）」。
- **爱发电链接**：改为 <https://afdian.com/a/swygxz>（B-1.1.3）。

### 2026-11-29 更新（DSH Mobile 免费开源）

- 为 DSH 制作了一些小插件（手机助手式），可以像手机助手一样快速调取应用（`dshphone`：打开 / 关闭 / 列应用等）。
- 为免 root 环境专门优化部分项目。

### 5.3（2026-11-21）

- **更换系统为 Debian 13 (trixie)**；
- **补齐编程环境**：预装 884 个 Debian 包 —— ripgrep / jq / tree / ffmpeg / ImageMagick 7 / pandoc / tesseract / poppler / ghostscript / sqlite3 / LibreOffice 25.2 / Python 3.13 全库 / gcc & binutils / adb；
- **包体**：约 1 GB（+ 解压后约 5 GB，合计约 6 GB）；
- 注：本次主要使用 dsh mobile；目前暂时没有针对 root 环境进行优化，可能下个版本就是相关更新，只是实现可能有些困难……

### 5.2

- **修掉「手动重启 / 重进 App 后 DSH 起不来」**（日志里的 `listen EADDRINUSE: address already in use 127.0.0.1:3080`）：停止时杀整棵进程树（proot → node → loader），启动前清理上次异常退出留下的残留 DSH 进程，并等 3080 真正空出来再启动；
- 控制台新增「清理残留 DSH 进程」；
- 5.0 / 5.1 → 5.2 走免解压采纳（rootfs 资产未变），聊天记录保持不动。

### 5.1

- **修掉「每次重开 App 都重新解压 rootfs」**：原来是按内置 DSH 版本判断运行时是否就绪，且标记文件路径少了一层 `rootfs/`；现在解压成功会写入手机版本标记（`.dsh-mobile-version` = `versionName (versionCode)`），同一版本重启直接复用，只有装了新版本才重解压；
- **版本自检**：控制台新增「版本自检 / 检查更新」，显示手机版本、运行时标记、内置 DSH 版本、rootfs 就绪状态，并可联网检查最新发布版本；
- **免解压升级**：rootfs 资产没有变化时，首次启动会「采纳」旧运行时并补写标记，不用再等一次解压；
- **升级保护加强**：`DSH_HOME` 暂存失败会中止解压；解压/恢复中断的暂存目录下次启动兜底搬回；自动清理 `rootfs.old-*` 残留。

### 5.0 相对 4.x

- **Harness 升级**：DSH `0.2.0-rc.2` → `0.2.2-rc.1`；
- **体积降到 1/3**：运行时改成 npm 官方 linux-arm64 部署，不再内置整棵 DSH 源码树和 pnpm store（4.x 为 894 MB，5.0 为 299.6 MB）；
- **完全文件访问**：启动脚本默认 `DSH_PERMISSION_MODE=danger-full-access`，Agent 可直接读写手机存储（含 `/sdcard`），不再逐次弹审批；
- **文件上传/下载**：WebView 支持「选择手机文件」上传，blob 下载自动落到「下载」目录；
- **控制台**：新增「文件权限与存储状态 / 重新申请存储权限 / 打开应用设置」；
- **升级保护**：覆盖安装保留聊天记录与登录状态（重解压 rootfs 时迁移 `DSH_HOME`）。

## 特性

- **单文件安装**：一个 APK 包含运行时 + DSH，装完即用；
- **零配置**：启动时自动解压 rootfs、自动启 proot/node、自动捕获 `dsh web: http://127.0.0.1:3080/?token=...` 并打开 WebView；
- **不需要 root**：proot 是用户态实现，普通 App 权限即可；
- **离线可用**：不依赖任何远程服务器；
- **后台保活**：前台服务 + 常驻通知，切后台或从最近任务划掉后 DSH 继续运行，通知里可直接停止；
- **老 WebView 兼容**：注入 ES2023/2024 polyfill（`Promise.withResolvers`、`AbortSignal.any` 等），Android 8+ 也能跑 DSH 前端；
- **修复补丁机制**：内置 `assets/overlay` 覆盖层，小修复不必重新打包整个 rootfs；
- **可诊断**：内置日志（含网页 console / JS 异常 / WebSocket 生命周期），悬浮「⋯」按钮随时查看、复制。

## 下载

**[Releases](https://github.com/mutoharohfiqhiabcd-source/dsh-mobile/releases/latest)**（最新：`b-1.1.9`）。GitHub 单文件大上传偶尔会 408 超时，所以 APK 拆成 12 卷上传（每卷 90 MiB，最后一卷约 19.7 MB）；把 part1～part12 全部下载后合并：

Windows（cmd）：

```
copy /b DSH-Mobile-B-1.1.9-arm64.apk.part1+DSH-Mobile-B-1.1.9-arm64.apk.part2+DSH-Mobile-B-1.1.9-arm64.apk.part3+DSH-Mobile-B-1.1.9-arm64.apk.part4+DSH-Mobile-B-1.1.9-arm64.apk.part5+DSH-Mobile-B-1.1.9-arm64.apk.part6+DSH-Mobile-B-1.1.9-arm64.apk.part7+DSH-Mobile-B-1.1.9-arm64.apk.part8+DSH-Mobile-B-1.1.9-arm64.apk.part9+DSH-Mobile-B-1.1.9-arm64.apk.part10+DSH-Mobile-B-1.1.9-arm64.apk.part11+DSH-Mobile-B-1.1.9-arm64.apk.part12 DSH-Mobile-B-1.1.9-arm64.apk
```

Linux / macOS / Termux：

```
cat DSH-Mobile-B-1.1.9-arm64.apk.part* > DSH-Mobile-B-1.1.9-arm64.apk   # 注意 part1..part12 按数字顺序
```

合并后应得到一个 **1,058,757,516 字节** 的 APK，SHA-256 见上表；合并说明见 Release 附件 `part-join-readme.txt`。

- GitHub Release 是本仓库的正式发布渠道；
- 国内镜像下载页：[gitee.com/dsh-mobile/dsh-mobile](https://gitee.com/dsh-mobile/dsh-mobile)；
- 历史版本都在 Releases 里。

## 安装

1. 下载并合并 APK，允许「安装未知来源应用」，安装；
2. 首次打开会请求存储权限（允许后 DSH 才能读写手机文件），随后解压 rootfs，约需 **10–20 分钟**；
3. 解压完成自动进入 DSH 界面，在界面里登录 / 配置自己的模型（首次使用会弹出密钥获取教程）。

**覆盖安装**：B-1.1.x / 5.3 / 5.2 / 5.1 / 5.0 / 4.7 / 4.8 可直接覆盖（签名相同，聊天记录会保留）；**4.3 及更早版本签名不同，需要先卸载**（会清数据）。

**需要**：arm64 手机、Android 8.0+、约 6 GB 空闲空间。

> APK **不包含任何 API key / 账号信息**，首次使用请在 DSH 里登录或配置自己的模型。

## 自己构建

- 4.x 的完整流水线（Termux 取 proot 运行时、生成 rootfs、无 Gradle 打包）：见 [docs/BUILD.md](docs/BUILD.md)；
- 5.0 的运行时构建方式（npm 跨平台部署 + 巨型 rootfs 重组）：见 [docs/BUILD-V5.md](docs/BUILD-V5.md)。

构建链没有 Gradle：`aapt2 → javac → d8 → 追加 classes.dex / rootfs → zipalign → apksigner`，全部手写在 PowerShell / Python 脚本里（原因：Android 上可执行文件必须在 `targetSdk ≤ 28` 的应用里用嵌入式打包方式，Gradle 那套在这里反而更麻烦）。

## 已知限制

- 只有 **arm64-v8a**（没有 x86 / armv7 的 rootfs）；
- rootfs 与原生模块都是 `linux-arm64 + glibc`，x86 模拟器跑不了；
- proot 有性能损耗（约 10–20%），耗电比原生高；
- 极端情况下系统仍可能回收进程（省电策略 / 低内存），长期后台使用建议把 App 加入电池优化白名单；
- 约 1 GB 体积主要来自 rootfs（884 个 Debian 包）与原生模块；当前没有针对 root 环境做优化，后续版本可能尝试；
- 仅用于个人学习 / 自用，非官方 DSH 发行版。

## 目录结构

```
apk/
  AndroidManifest.xml        # targetSdk 28（关键：允许 exec/dlopen 应用私有目录）
  src/com/dsh/mobile/        # MainActivity（WebView + 日志桥 + 文件选择/下载）、ProotServer、RuntimeInstaller、TarGzExtractor
  res/                       # 图标（官方 DSH favicon 渲染）、布局、主题
  assets/
    polyfill.js              # ES2023/2024 polyfill
    instrument.js            # console / 异常 / WebSocket 诊断
    runtime/                 # proot 二进制（由 scripts/fetch-runtime.sh 生成）
    overlay/                 # 原生模块覆盖层（由 scripts/fetch-overlay.sh 生成）
    rootfs.tar.gz            # 由 rootfs 脚本生成后放入（不入库）
rootfs/                      # 在 Termux 里构建 Debian + Node + DSH rootfs 的脚本（4.x 路线）
scripts/                     # 依赖获取、图标渲染、校验脚本
site/                        # 下载页（Netlify / Cloudflare Pages 直接指向这里的 index.html）
legacy/termux/               # 早期「Termux 里跑」方案，仅存档参考
docs/                        # 构建、架构、部署、踩坑记录
build-apk.ps1                # 无 Gradle 打包脚本
```

## 踩坑记录

构建这类「把 Linux 运行时塞进 Android」的项目有一堆反直觉的坑（targetSdk、proot loader、`--link2symlink`、pnpm workspace、aapt2 大资产压缩、WebView 缺新 API……），都写在 [docs/LESSONS.md](docs/LESSONS.md) 里了，二次开发前建议先读。

## 许可证

本项目代码以 [MIT](LICENSE) 发布。

第三方组件各自遵循其许可证：

- **DeepSeek Harness**：见其仓库许可证；本项目只是把官方发行内容装进 APK；
- **proot**（Termux 构建）：GPL-2.0；
- **Debian rootfs**：各软件包各自的许可证（主要为 GPL/LGPL/BSD/MIT）；
- **Node.js**：MIT；
- **图标**：取自 DSH 官方仓库 `apps/web/public/favicon.svg`。

本项目与 DeepSeek 官方无关，仅供学习研究。

## 致谢

- [deepseek-ai/deepseek-harness](https://github.com/deepseek-ai/deepseek-harness) — DSH 本体
- [Termux](https://termux.dev) / [proot](https://proot-me.github.io) — 免 root Linux 环境
- [proot-distro](https://github.com/termux/proot-distro) — Debian rootfs 管理思路
