package com.dsh.mobile;

import android.content.Context;
import android.util.Log;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/* loaded from: D:\1231\dsh-mobile\recover\classes.dex */
public final class ProotServer {
    private static final String TAG = "DshProot";
    private static final Pattern TOKEN_URL = Pattern.compile("http://127\\.0\\.0\\.1:3080/\\?token=[A-Za-z0-9_-]+");
    private Process proc;
    private volatile boolean stopped;

    public interface Listener {
        void onExit(int i);

        void onLog(String str);

        void onReady(String str);
    }

    public boolean isRunning() {
        Process process = this.proc;
        return process != null && process.isAlive();
    }

    public void start(Context context, final Listener listener) throws IOException {
        File filesDir = context.getFilesDir();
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
        this.proc = processBuilder.start();
        Thread thread = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                ProotServer.this.m22lambda$start$0$comdshmobileProotServer(listener);
            }
        }, "proot-out");
        Thread thread2 = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda1
            @Override // java.lang.Runnable
            public final void run() {
                ProotServer.this.m23lambda$start$1$comdshmobileProotServer(listener);
            }
        }, "proot-err");
        thread.setDaemon(true);
        thread2.setDaemon(true);
        thread.start();
        thread2.start();
        Thread thread3 = new Thread(new Runnable() { // from class: com.dsh.mobile.ProotServer$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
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
        Process process = this.proc;
        if (process != null) {
            try {
                process.destroy();
                Thread.sleep(200L);
                if (this.proc.isAlive()) {
                    this.proc.destroyForcibly();
                }
            } catch (Exception e) {
            }
            this.proc = null;
        }
    }
}
