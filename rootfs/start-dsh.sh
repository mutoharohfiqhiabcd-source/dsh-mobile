#!/bin/bash
cd /root || exit 1
# 必须清掉 Termux 继承来的 PATH，否则会用到 Android 版 node
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
export HOME=/root
export DSH_HOME=/root/.dsh-phone
export NODE_OPTIONS=--max-old-space-size=2048
# DSH Mobile 5.0：默认给 Agent「完全文件访问」权限（可读写手机任意文件，含 /sdcard），
# 并且不再默认弹审批。想收回权限时：在 DSH 会话里输入 /permission workspace-write。
export DSH_PERMISSION_MODE=danger-full-access
# 内置 DSH（Harness）0.2.2-rc.1：npm 部署在 /opt/dsh/node_modules，
# 工作区 = /root，手机存储 = /sdcard，Web UI 只听 127.0.0.1:3080（由 App 内 WebView 访问）。
exec node /opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js --profile web --port 3080 --no-open
