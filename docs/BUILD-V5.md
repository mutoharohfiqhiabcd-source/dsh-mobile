# 5.0 构建说明（npm 部署路线）

5.0 换了运行时来源：不再把 DSH 源码树 + pnpm store 打进 rootfs，而是装一份
**npm 官方 linux-arm64 部署**（`npm install --os=linux --cpu=arm64 --libc=glibc`），
安装包因此从 894 MB 降到 299.6 MB。

4.x 的完整流水线见 [BUILD.md](BUILD.md)（工具链、aapt2/javac/d8 打包、自检清单都通用），
本文件只写 5.0 变更的部分。

## 1. 取 arm64 的 DSH npm 部署

在任意一台有网络的机器上（Windows/Linux 都行，**不要**在 macOS 上跑，`--libc` 只在 Linux 上生效）：

```bash
mkdir dsh-arm && cd dsh-arm
cat > package.json <<'EOF'
{
  "name": "dsh-arm-runtime",
  "private": true,
  "dependencies": {
    "@deepseek-ai/dsh": "0.2.2-rc.1"
  }
}
EOF

npm install --os=linux --cpu=arm64 --libc=glibc \
  --ignore-scripts --registry=https://registry.npmmirror.com
```

要点：

- `--os/--cpu/--libc` 让 npm 解析出 linux-arm64 的 optional 依赖（原生 prebuild 全在里面）：
  `node-addon-system`、`sharp` + `libvips`、`koffi`、`ripgrep`、`node-addon-require-builtin`、
  `sherpa`、`node-pty` 等；缺一个都会在手机上首次启动时报 `MODULE_NOT_FOUND` / `ELF` 错误。
- `--ignore-scripts` 跳过 postinstall（跨平台跑不了本机脚本），装完要**按各包 `package.json`
  的 `bin` 字段重建 `node_modules/.bin` 里的符号链接**，否则插件找不到可执行入口。
- 国内用 npmmirror（约 2 分钟 600+ 包）；直连 registry.npmjs.org 会慢到每包几百秒。

## 2. 重组 rootfs

以**上一版 rootfs** 为基底（Debian 13 (trixie) + Node 24 这一层不变），只替换 DSH：

1. 流式读取旧 `rootfs.tar.gz`，跳过 `opt/dsh/**`、`root/.local/**`、`root/start-dsh.sh`；
2. 写入新的 `opt/dsh/node_modules/...`（上面的 npm 部署）与版本标记文件；
3. 写入 `root/start-dsh.sh`（启动器，见 `rootfs/start-dsh.sh`）；
4. 保留一个 `/root/.dsh-phone` 骨架作为 `DSH_HOME`（首次启动由 App 恢复用户数据）。

两个必须注意的坑：

- **必须用 GNU tar 长文件名格式**（`L` / `K` 记录）。App 端解压器只认 GNU 记录，不认 PAX
  （`x` / `g`），否则超过 100 字符的路径会被悄悄丢掉（这个 rootfs 里有 1.3 万多个这样的路径）。
- 基底 rootfs 里如果带旧版 `opt/dsh` 源码树，要整段跳过，否则体积下不去也容易混进旧依赖。

校验：解压条目数、`opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js` 存在、`node` 可执行、
所有原生 `.node` 是 `ELF aarch64`。

## 3. 打包 APK

```bash
# 1) aapt2 / javac / d8 产出 classes.dex（同 BUILD.md）
# 2) 用新版 rootfs.tar.gz 替换 assets/rootfs.tar.gz（STORED，不压缩）
# 3) 替换 classes.dex、追加 assets/overlay/**
# 4) 二进制改 AndroidManifest.xml 里的 versionCode / versionName
# 5) zipalign -p 4 && apksigner sign
```

- `assets/rootfs.tar.gz` 必须是 **STORED**：压缩过的巨量资产在部分设备上会让 aapt2/zip
  对齐失败，也会让首次解压慢一倍；
- `versionName` 二进制补丁要求新旧字符串**等长**（例如 `4.8` → `5.0`），否则会跳过；
- 如果以「上一版发布 APK」为基底重新打包，注意先删掉基底里已有的 overlay 条目，避免 ZIP 内
  出现重名文件。

## 4. 启动器与权限

`rootfs/start-dsh.sh` 是 5.0 的启动器：

```bash
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export HOME=/root
export DSH_HOME=/root/.dsh-phone
export NODE_OPTIONS=--max-old-space-size=2048
export DSH_PERMISSION_MODE=danger-full-access      # 5.0 默认完全文件访问
exec node /opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js \
     --profile web --port 3080 --no-open
```

- DSH `0.2.2` 起 webserver 配置**不接受通配地址 `0.0.0.0`**，绑定 `127.0.0.1` 即可（WebView 在本机访问）；
- `--no-open` 关掉服务端自己拉浏览器（Android 上没有意义），token URL 由 App 从 stdout 抓；
- `DSH_PERMISSION_MODE=danger-full-access` 让内置 Agent 直接读写 `/sdcard`，不需要逐次审批；
  想收回权限就在会话里输入 `/permission workspace-write`。

## 5. 自检

- 冷启动日志应出现手机版本 + 内置 DSH 版本：`DSH Mobile 5.1 (23) 启动（内置 DSH 0.2.2-rc.1…）`；
- 首次解压日志：`rootfs 解压完成: <条目数> 条目（手机版本 5.1 (23)，内置 DSH 0.2.2-rc.1）`；
- 解压耗时（PC 上 78 秒 / 手机 3–8 分钟属正常）；
- **同一版本再次启动不应重新解压**（日志直接 start DSH）；只有 App 版本变了（运行时标记 `.dsh-mobile-version` 与当前 `versionName (versionCode)` 不一致）才会重解压；
- 覆盖安装同一签名的旧版本时，`DSH_HOME`（`/root/.dsh-phone`）要迁移成功，聊天记录不丢；
- 5.0 → 5.1 这种「rootfs 资产没变、只改了 App」的升级会走「免解压采纳」：首次启动直接补写手机版本标记；
- 手机端自检入口：DSH 界面右上角「⋯」→「版本自检 / 检查更新」，可看手机版本 / 运行时标记 / rootfs 就绪状态，并能联网检查最新发布版本；
- 重启/重开 App 不应再出现 `listen EADDRINUSE: 127.0.0.1:3080`：停止会杀整棵 proot 进程树，启动前会清理残留 DSH 进程并等端口空出；控制台里也有「清理残留 DSH 进程」可手动兜底。
