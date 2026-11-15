package com.dsh.mobile;

import android.content.Context;
import android.os.Process;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用 proot 启动内置 DSH 的进程管理。
 *
 * 5.2 起负责两个容易翻车的地方：
 * 1) 停止/重启时先杀整棵进程树（proot → node），否则 node 会变成孤儿继续占着 3080；
 * 2) 启动前清理上一次异常退出留下的残留 DSH/proot 进程，并等端口真正空出来再启动。
 */
public final class ProotServer {
    private static final String TAG = "DshProot";
    private static final Pattern TOKEN_URL = Pattern.compile("http://127\\.0\\.0\\.1:(\\d+)/\\?token=[A-Za-z0-9_-]+");
    private static final int DEFAULT_PORT = 3080;
    private static final int PORT_WAIT_MS = 12000;

    private java.lang.Process proc;
    private volatile boolean stopped;
    private File filesDir;

    public interface Listener {
        void onExit(int i);

        void onLog(String str);

        void onReady(String str);
    }

    public boolean isRunning() {
        java.lang.Process process = this.proc;
        return process != null && process.isAlive();
    }

    public void start(Context context, final Listener listener) throws IOException {
        File filesDir = context.getFilesDir();
        this.filesDir = filesDir;
        File file = new File(filesDir, "runtime");
        File file2 = new File(filesDir, "rootfs");
        File file3 = new File(filesDir, "tmp");
        file3.mkdirs();
        File file4 = new File(file, "proot");
        File file5 = new File(file, "loader");
        if (!file4.exists()) {
            throw new IOException("proot 不存在: " + file4);
        }
        if (!file5.exists()) {
            throw new IOException("proot loader 不存在: " + file5);
        }

        // 0) 启动前清理残留：App 被系统杀掉时 proot 的子进程 node 可能变成孤儿，继续占着 3080
        int cleaned = killOrphanRuntime(filesDir);
        if (cleaned > 0) {
            Log.i(TAG, "启动前清理残留 DSH 进程 " + cleaned + " 个");
            if (listener != null) {
                listener.onLog("[proc] 已清理残留 DSH 进程 " + cleaned + " 个");
            }
        }
        if (!waitPortFree(DEFAULT_PORT, PORT_WAIT_MS)) {
            throw new IOException("127.0.0.1:3080 仍被占用（残留 DSH 进程无法清理）。请到「设置 → 应用 → DSH → 强行停止」后重开 App");
        }

        ArrayList arrayList = new ArrayList();
        arrayList.add(file4.getAbsolutePath());
        arrayList.add("--link2symlink");
        arrayList.add("-r");
        arrayList.add(file2.getAbsolutePath());
        arrayList.add("-b");
        arrayList.add("/dev");
        arrayList.add("-b");
        arrayList.add("/proc");
        arrayList.add("-b");
        arrayList.add("/sys");
        arrayList.add("-b");
        arrayList.add("/sdcard");
        arrayList.add("-b");
        arrayList.add("/storage");
        arrayList.add("-w");
        arrayList.add("/root");
        arrayList.add("/usr/bin/env");
        arrayList.add("-i");
        arrayList.add("HOME=/root");
        arrayList.add("PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        arrayList.add("TERM=xterm-256color");
        arrayList.add("LANG=C.UTF-8");
        arrayList.add("/bin/bash");
        arrayList.add("/root/start-dsh.sh");
        ProcessBuilder processBuilder = new ProcessBuilder(arrayList);
        Map<String, String> environment = processBuilder.environment();
        environment.put("LD_LIBRARY_PATH", file.getAbsolutePath());
        environment.put("PROOT_LOADER", file5.getAbsolutePath());
        environment.put("PROOT_LOADER_32", new File(file, "loader32").getAbsolutePath());
        environment.put("PROOT_TMP_DIR", file3.getAbsolutePath());
        environment.put("PROOT_NO_SECCOMP", "1");
        processBuilder.directory(file2);
        processBuilder.redirectErrorStream(false);
        Log.i(TAG, "exec: " + arrayList.size() + " args, proot=" + file4);
        this.stopped = false;
        this.proc = processBuilder.start();
        Thread thread = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public void run() {
                ProotServer.this.m22lambda$start$0$comdshmobileProotServer(listener);
            }
        }, "proot-out");
        Thread thread2 = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public void run() {
                ProotServer.this.m23lambda$start$1$comdshmobileProotServer(listener);
            }
        }, "proot-err");
        thread.setDaemon(true);
        thread2.setDaemon(true);
        thread.start();
        thread2.start();
        Thread thread3 = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public void run() {
                ProotServer.this.m24lambda$start$2$comdshmobileProotServer(listener);
            }
        }, "proot-wait");
        thread3.setDaemon(true);
        thread3.start();
    }

    /* renamed from: lambda$start$0$com-dsh-mobile-ProotServer, reason: not valid java name */
    /* synthetic */ void m22lambda$start$0$comdshmobileProotServer(Listener listener) {
        pump(this.proc.getInputStream(), listener, "out");
    }

    /* renamed from: lambda$start$1$com-dsh-mobile-ProotServer, reason: not valid java name */
    /* synthetic */ void m23lambda$start$1$comdshmobileProotServer(Listener listener) {
        pump(this.proc.getErrorStream(), listener, "err");
    }

    /* renamed from: lambda$start$2$com-dsh-mobile-ProotServer, reason: not valid java name */
    /* synthetic */ void m24lambda$start$2$comdshmobileProotServer(Listener listener) {
        try {
            int waitFor = this.proc.waitFor();
            if (!this.stopped) {
                listener.onExit(waitFor);
            }
        } catch (InterruptedException e) {
        }
    }

    private void pump(InputStream inputStream, Listener listener, String str) {
        try {
            BufferedReader bufferedReader = new BufferedReader(new InputStreamReader(inputStream, Charset.forName("UTF-8")), 8192);
            while (true) {
                try {
                    String readLine = bufferedReader.readLine();
                    if (readLine == null || this.stopped) {
                        break;
                    }
                    listener.onLog("[" + str + "] " + readLine);
                    Matcher matcher = TOKEN_URL.matcher(readLine);
                    if (matcher.find()) {
                        listener.onReady(matcher.group());
                    }
                } finally {
                }
            }
            bufferedReader.close();
        } catch (IOException e) {
            if (!this.stopped) {
                listener.onLog("[err] 读取输出失败: " + e.getMessage());
            }
        }
    }

    public void stop() {
        this.stopped = true;
        java.lang.Process process = this.proc;
        int pid = -1;
        try {
            pid = process == null ? -1 : (int) process.pid();
        } catch (Throwable th) {
            pid = -1;
        }
        if (pid > 0) {
            // 关键：先杀整棵进程树（node / bash / loader 都是 proot 的后代）
            killTree(pid);
        }
        if (process != null) {
            try {
                process.destroy();
            } catch (Exception e) {
            }
            try {
                process.waitFor(2L, TimeUnit.SECONDS);
            } catch (Exception e2) {
            }
            try {
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
            } catch (Exception e3) {
            }
            this.proc = null;
        }
        // proot 被杀了但 node 可能已被 reparent 成孤儿：按可执行路径再补一刀
        if (this.filesDir != null) {
            int cleaned = killOrphanRuntime(this.filesDir);
            if (cleaned > 0) {
                Log.i(TAG, "停止后补清理残留进程 " + cleaned + " 个");
            }
        }
        if (!waitPortFree(DEFAULT_PORT, 4000)) {
            Log.w(TAG, "停止后 127.0.0.1:3080 仍被占用（可能有后台残留）");
        }
    }

    /** 杀掉本 App 名下、命令行属于 DSH/proot 运行时的残留进程（含被 reparent 的孤儿）。 */
    public static int killOrphanRuntime(File filesDir) {
        int killed = 0;
        int myUid = Process.myUid();
        int myPid = Process.myPid();
        String prootPath = filesDir == null ? null : new File(new File(filesDir, "runtime"), "proot").getAbsolutePath();
        String loaderPath = filesDir == null ? null : new File(new File(filesDir, "runtime"), "loader").getAbsolutePath();
        File[] entries = new File("/proc").listFiles();
        if (entries == null) {
            return 0;
        }
        List<Integer> targets = new ArrayList<>();
        for (File entry : entries) {
            String name = entry.getName();
            if (!isDigits(name)) {
                continue;
            }
            int pid = Integer.parseInt(name);
            if (pid <= 1 || pid == myPid) {
                continue;
            }
            if (uidOf(entry) != myUid) {
                continue;
            }
            String cmdline = readProcFile(entry, "cmdline");
            if (cmdline == null || cmdline.isEmpty()) {
                continue;
            }
            String flat = cmdline.replace('\0', ' ').trim();
            boolean ours = flat.contains("/opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js")
                    || flat.contains("/root/start-dsh.sh")
                    || (prootPath != null && flat.contains(prootPath))
                    || (loaderPath != null && flat.contains(loaderPath));
            if (ours) {
                targets.add(pid);
            }
        }
        for (int pid : targets) {
            try {
                // 先杀 node（释放 3080），再杀 proot/loader
                Process.killProcess(pid);
                killed++;
                Log.i(TAG, "killed orphan pid=" + pid);
            } catch (Exception e) {
                Log.w(TAG, "kill orphan failed pid=" + pid + " (" + e + ")");
            }
        }
        return killed;
    }

    /** 递归杀掉 pid 及其全部后代（先杀叶子，避免中间进程先死让孤儿挂到 init 下）。 */
    private static void killTree(int rootPid) {
        Map<Integer, List<Integer>> children = new HashMap<>();
        File[] entries = new File("/proc").listFiles();
        if (entries != null) {
            for (File entry : entries) {
                if (!isDigits(entry.getName())) {
                    continue;
                }
                int pid = Integer.parseInt(entry.getName());
                int ppid = ppidOf(entry);
                if (ppid <= 0) {
                    continue;
                }
                List<Integer> list = children.get(ppid);
                if (list == null) {
                    list = new ArrayList<>();
                    children.put(ppid, list);
                }
                list.add(pid);
            }
        }
        List<Integer> order = new ArrayList<>();
        collectPostOrder(children, rootPid, order);
        for (int pid : order) {
            try {
                Process.killProcess(pid);
            } catch (Exception e) {
            }
        }
    }

    private static void collectPostOrder(Map<Integer, List<Integer>> children, int pid, List<Integer> out) {
        List<Integer> list = children.get(pid);
        if (list != null) {
            for (int child : list) {
                collectPostOrder(children, child, out);
            }
        }
        out.add(pid);
    }

    private static int ppidOf(File procEntry) {
        String stat = readProcFile(procEntry, "stat");
        if (stat == null) {
            return -1;
        }
        int close = stat.lastIndexOf(')');
        if (close < 0 || close + 2 >= stat.length()) {
            return -1;
        }
        String[] parts = stat.substring(close + 2).trim().split("\\s+");
        if (parts.length < 2) {
            return -1;
        }
        try {
            return Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int uidOf(File procEntry) {
        String status = readProcFile(procEntry, "status");
        if (status == null) {
            return -1;
        }
        for (String line : status.split("\n")) {
            if (!line.startsWith("Uid:")) {
                continue;
            }
            String[] parts = line.substring(4).trim().split("\\s+");
            if (parts.length == 0) {
                return -1;
            }
            try {
                return Integer.parseInt(parts[0]);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        return -1;
    }

    private static String readProcFile(File procEntry, String name) {
        try {
            return new String(Files.readAllBytes(new File(procEntry, name).toPath()), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean isDigits(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static boolean waitPortFree(int port, int timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        do {
            if (portFree(port)) {
                return true;
            }
            try {
                Thread.sleep(250L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        } while (System.currentTimeMillis() < deadline);
        return portFree(port);
    }

    /** 本机 127.0.0.1:port 是否还能被绑定（能绑定 = 没有进程在监听）。 */
    private static boolean portFree(int port) {
        ServerSocket socket = null;
        try {
            socket = new ServerSocket();
            socket.setReuseAddress(false);
            socket.bind(new InetSocketAddress("127.0.0.1", port), 1);
            return true;
        } catch (Exception e) {
            return false;
        } finally {
            if (socket != null) {
                try {
                    socket.close();
                } catch (Exception e2) {
                }
            }
        }
    }
}
