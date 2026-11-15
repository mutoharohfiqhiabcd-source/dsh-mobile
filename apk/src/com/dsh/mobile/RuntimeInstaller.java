package com.dsh.mobile;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import com.dsh.mobile.RuntimeInstaller;
import com.dsh.mobile.TarGzExtractor;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

/* loaded from: D:\1231\dsh-mobile\recover\classes.dex */
public final class RuntimeInstaller {
    public static final String ASSET_ROOTFS = "rootfs.tar.gz";
    /** 解压进行中标记：存在则表示上次解压未完成，启动时应清理重来。 */
    public static final String MARK_IN_PROGRESS = ".dsh-extract-in-progress";
    /** 内置 DSH（Harness）版本：只用于自检显示；是否重新解压改由「手机版本标记」决定。 */
    public static final String HARNESS_VERSION = "0.2.2-rc.1";
    public static final String MARK_HARNESS = "opt/dsh/.dsh-mobile-harness";
    /** 手机版本标记：解压成功时写入 rootfs 根目录，内容=当前 App「versionName (versionCode)」。 */
    public static final String MARK_MOBILE = ".dsh-mobile-version";
    /**
     * 与当前内置 rootfs 资产内容一致的旧手机版本：这些版本升上来可以「免解压采纳」。
     * 内置 rootfs 资产变了就要同步删掉不再同资产的版本（否则会漏一次重解压）。
     */
    private static final String[] COMPATIBLE_RUNTIME_VERSIONS = {"5.0", "5.1"};
    /** 重建 rootfs 时暂存用户数据（/root/.dsh-phone：聊天记录 / 登录凭据 / 设置）的目录名。 */
    private static final String PRESERVED_HOME = "dsh-home-preserved";
    private static final String[] BINARIES = {"proot", "loader", "loader32", "libtalloc.so.2", "libandroid-shmem.so"};
    public static final long NEED_BYTES = 1258291200;
    private static final String TAG = "DshInstaller";

    public interface Logger {
        void log(String str);
    }

    public interface Progress {
        void onProgress(long j, String str);
    }

    private RuntimeInstaller() {
    }

    public static String describeEnv(Context context) {
        StringBuilder sb = new StringBuilder();
        File filesDir = context.getFilesDir();
        File cacheDir = context.getCacheDir();
        sb.append("filesDir=").append(filesDir == null ? "null" : filesDir.getAbsolutePath()).append('\n');
        if (filesDir != null) {
            sb.append("  exists=").append(filesDir.exists()).append(" isDir=").append(filesDir.isDirectory()).append(" canWrite=").append(filesDir.canWrite()).append(" usable=").append((filesDir.getUsableSpace() / 1024) / 1024).append(" MB").append(" total=").append((filesDir.getTotalSpace() / 1024) / 1024).append(" MB").append('\n');
        }
        sb.append("cacheDir=").append(cacheDir != null ? cacheDir.getAbsolutePath() : "null").append('\n');
        sb.append("sdkInt=").append(Build.VERSION.SDK_INT).append(" abi=").append(Build.SUPPORTED_ABIS[0]).append('\n');
        return sb.toString();
    }

    public static void installBinaries(Context context) throws IOException {
        File file = new File(context.getFilesDir(), "runtime");
        if (!file.exists() && !file.mkdirs()) {
            throw new IOException("无法创建 runtime 目录: " + file + "（父目录存在=" + file.getParentFile().exists() + "，可写=" + file.getParentFile().canWrite() + "）");
        }
        for (String str : BINARIES) {
            File file2 = new File(file, str);
            if (file2.exists() && file2.length() > 0) {
                file2.setExecutable(true, false);
            } else {
                InputStream open = context.getAssets().open("runtime/" + str);
                try {
                    FileOutputStream fileOutputStream = new FileOutputStream(file2);
                    try {
                        byte[] bArr = new byte[65536];
                        while (true) {
                            int read = open.read(bArr);
                            if (read <= 0) {
                                break;
                            } else {
                                fileOutputStream.write(bArr, 0, read);
                            }
                        }
                        fileOutputStream.close();
                        if (open != null) {
                            open.close();
                        }
                        if (!file2.setExecutable(true, false)) {
                            throw new IOException("无法设置可执行权限: " + str);
                        }
                        Log.i(TAG, "installed " + str + " (" + file2.length() + " B)");
                    } finally {
                    }
                } catch (Throwable th) {
                    if (open != null) {
                        try {
                            open.close();
                        } catch (Throwable th2) {
                            th.addSuppressed(th2);
                        }
                    }
                    throw th;
                }
            }
        }
    }

    public static boolean hasBundledRootfs(Context context) {
        String[] list = null;
        try {
            list = context.getAssets().list("");
        } catch (IOException e) {
            Log.w(TAG, "list assets failed", e);
        }
        if (list == null) {
            return false;
        }
        for (String str : list) {
            if (str.equals(ASSET_ROOTFS) || str.equals("rootfs.tar.gz.gz")) {
                return true;
            }
        }
        return false;
    }

    public static InputStream openBundledRootfs(Context context) throws IOException {
        try {
            return context.getAssets().open(ASSET_ROOTFS);
        } catch (IOException e) {
            return context.getAssets().open("rootfs.tar.gz.gz");
        }
    }

    /** 当前手机 App 的 versionName（自检用，不是 DSH 版本）。 */
    public static String mobileVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "unknown" : info.versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

    /** 当前手机 App 版本全量标识：versionName (versionCode)。 */
    public static String mobileVersion(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            String name = info.versionName == null ? "unknown" : info.versionName;
            long code = Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
            return name + " (" + code + ")";
        } catch (Exception e) {
            return "unknown";
        }
    }

    /** 读取一个标记文件（不存在/读失败返回 null）。 */
    public static String readMarker(File file) {
        try {
            if (!file.isFile()) {
                return null;
            }
            String text = new String(Files.readAllBytes(file.toPath()), "UTF-8").trim();
            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeMarkerQuietly(File file, String text) {
        try {
            File parent = file.getAbsoluteFile().getParentFile();
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
                Log.w(TAG, "创建标记目录失败: " + parent);
            }
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(text.getBytes("UTF-8"));
            }
        } catch (Exception e) {
            Log.w(TAG, "写标记失败: " + file + " (" + e + ")");
        }
    }

    /** rootfs 里记录的手机版本（缺失返回 null）。 */
    public static String runtimeMobileVersion(Context context) {
        return readMarker(new File(new File(context.getFilesDir(), "rootfs"), MARK_MOBILE));
    }

    /** rootfs 里记录的 DSH harness 版本（缺失返回 null）。 */
    public static String runtimeHarnessVersion(Context context) {
        return readMarker(new File(new File(context.getFilesDir(), "rootfs"), MARK_HARNESS));
    }

    public static String emptyToDash(String value) {
        return value == null ? "缺失" : value;
    }

    /**
     * 运行时就绪判断（自检核心）：rootfs 完整，且由**当前手机版本**解压。
     * 判据用手机版本而不是 DSH 版本：装同一版本 App 重启时直接复用，不再重新解压。
     */
    public static boolean rootfsReady(Context context) {
        File filesDir = context.getFilesDir();
        File rootfs = new File(filesDir, "rootfs");
        if (new File(rootfs, MARK_IN_PROGRESS).exists()) {
            Log.w(TAG, "上次解压未完成（存在进行中标记），判为未就绪");
            return false;
        }
        if (!new File(rootfs, "etc/debian_version").exists()) {
            return false;
        }
        if (!new File(rootfs, "opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js").exists()) {
            Log.w(TAG, "rootfs 存在但缺少 @deepseek-ai/dsh，判定为旧版损坏 rootfs");
            return false;
        }
        String current = mobileVersion(context);
        String recorded = readMarker(new File(rootfs, MARK_MOBILE));
        if (!current.equals(recorded)) {
            Log.w(TAG, "运行时手机版本标记=" + recorded + "，当前手机版本=" + current + "，需要重新解压内置 rootfs");
            return false;
        }
        return true;
    }

    /**
     * 免解压采纳：5.1 的 rootfs 资产与 5.0 完全相同，所以 5.0 解出来的 runtime
     * 可以直接标记成当前手机版本，避免升级后第一次启动白等 3-8 分钟重新解压。
     * 只采纳「内置 DSH 版本一致」的旧 runtime，DSH 升级时仍会正常重新解压。
     */
    public static boolean adoptLegacyRuntimeIfPossible(Context context) {
        File filesDir = context.getFilesDir();
        File rootfs = new File(filesDir, "rootfs");
        String current = mobileVersion(context);
        String recorded = readMarker(new File(rootfs, MARK_MOBILE));
        if (current.equals(recorded)) {
            return false;
        }
        if (new File(rootfs, MARK_IN_PROGRESS).exists()) {
            return false;
        }
        if (!new File(rootfs, "etc/debian_version").exists()) {
            return false;
        }
        if (!new File(rootfs, "opt/dsh/node_modules/@deepseek-ai/dsh/lib/bin.js").exists()) {
            return false;
        }
        if (recorded != null) {
            // 有标记：只有「同 rootfs 资产」的旧版本才能直接采纳，避免 DSH/rootfs 升级时跳过重解压
            String recordedName = recorded;
            int space = recordedName.indexOf(' ');
            if (space > 0) {
                recordedName = recordedName.substring(0, space);
            }
            if (!isCompatibleRuntimeVersion(recordedName)) {
                Log.i(TAG, "旧运行时 " + recorded + " 与当前 rootfs 资产不同，需要重新解压");
                return false;
            }
        } else if (!HARNESS_VERSION.equals(readMarker(new File(rootfs, MARK_HARNESS)))) {
            Log.i(TAG, "无手机版本标记且 DSH 版本不一致，需要重新解压");
            return false;
        }
        writeMarkerQuietly(new File(rootfs, MARK_MOBILE), current);
        Log.i(TAG, "免解压采纳运行时（" + (recorded == null ? "无标记" : recorded) + " → " + current + "）");
        return true;
    }

    private static boolean isCompatibleRuntimeVersion(String versionName) {
        for (String item : COMPATIBLE_RUNTIME_VERSIONS) {
            if (item.equals(versionName)) {
                return true;
            }
        }
        return false;
    }

    /** 版本自检文本（控制台「版本自检」显示）。 */
    public static String describeRuntime(Context context) {
        File filesDir = context.getFilesDir();
        File rootfs = new File(filesDir, "rootfs");
        StringBuilder sb = new StringBuilder();
        sb.append("手机版本: ").append(mobileVersion(context)).append('\n');
        sb.append("运行时标记: ").append(emptyToDash(runtimeMobileVersion(context))).append('\n');
        sb.append("内置 DSH: ").append(HARNESS_VERSION).append('\n');
        sb.append("rootfs 里的 DSH: ").append(emptyToDash(runtimeHarnessVersion(context))).append('\n');
        sb.append("rootfs 就绪: ").append(rootfsReady(context) ? "是 ✅（同版本重启不会重新解压）" : "否 ❌（下次启动会重新解压）").append('\n');
        sb.append("解压未完成: ").append(new File(rootfs, MARK_IN_PROGRESS).exists() ? "是" : "否").append('\n');
        sb.append("用户数据暂存: ").append(new File(filesDir, PRESERVED_HOME).isDirectory() ? "有（启动时自动搬回）" : "无").append('\n');
        if (new File(filesDir, PRESERVED_HOME + "-old").isDirectory()) {
            sb.append("旧暂存备份: ").append(new File(filesDir, PRESERVED_HOME + "-old").getName()).append('\n');
        }
        sb.append("存储可用: ").append((filesDir.getUsableSpace() / 1024) / 1024).append(" MB");
        return sb.toString();
    }

    /** 清理上次解压留下的 rootfs.old-* 目录（老 bug 每次重解压可能留下一堆）。 */
    public static void cleanupStaleRuntimeDirs(Context context) {
        File filesDir = context.getFilesDir();
        File[] list = filesDir.listFiles();
        if (list == null) {
            return;
        }
        for (File child : list) {
            if (child.getName().startsWith("rootfs.old-")) {
                Log.i(TAG, "清理上次解压残留: " + child.getAbsolutePath());
                deleteQuietly(child);
            }
        }
    }

    /** 启动兜底：上次解压/恢复中断留下的暂存 DSH_HOME，先搬回再启动。 */
    public static boolean recoverPreservedHome(Context context) {
        File filesDir = context.getFilesDir();
        File rootfs = new File(filesDir, "rootfs");
        File preserved = new File(filesDir, PRESERVED_HOME);
        if (!preserved.isDirectory() || !rootfs.isDirectory()) {
            return false;
        }
        restorePreservedHome(new File(rootfs, "root"), filesDir);
        boolean ok = !preserved.exists();
        Log.i(TAG, "启动兜底迁移用户数据: " + (ok ? "成功" : "仍失败，暂存目录保留以便下次重试"));
        return ok;
    }

    /** 上次解压是否被中断（存在进行中标记）。 */
    public static boolean hasInterruptedExtraction(File file) {
        return new File(new File(file, "rootfs"), MARK_IN_PROGRESS).exists();
    }

    public static long extractRootfs(Context context, InputStream inputStream, File file, final Progress progress) throws IOException {
        File parentFile = file.getAbsoluteFile().getParentFile();
        if (parentFile == null) {
            throw new IOException("目标目录无父目录: " + file);
        }
        if (!parentFile.exists() && !parentFile.mkdirs()) {
            throw new IOException("无法创建父目录: " + parentFile);
        }
        long usableSpace = parentFile.getUsableSpace();
        if (usableSpace > 0 && usableSpace < NEED_BYTES) {
            throw new IOException("存储空间不足：可用 " + ((usableSpace / 1024) / 1024) + " MB，至少需要 " + ((NEED_BYTES / 1024) / 1024) + " MB");
        }
        // 0) 暂存用户数据（DSH_HOME：聊天记录 / 登录凭据 / 设置），重建 rootfs 后原样搬回
        File preservedHome = new File(parentFile, PRESERVED_HOME);
        File staleHome = new File(parentFile, PRESERVED_HOME + "-old");
        File previousHome = new File(file, "root/.dsh-phone");
        if (previousHome.isDirectory()) {
            if (preservedHome.exists()) {
                // 上次迁移没搬回去：先把更旧的一份挪到 -old，保住当前数据
                deleteQuietly(staleHome);
                if (!preservedHome.renameTo(staleHome)) {
                    throw new IOException("用户数据暂存目录无法挪动，已中止解压以免丢数据: " + preservedHome);
                }
                Log.w(TAG, "发现上次未恢复的用户数据，已挪到 " + staleHome.getAbsolutePath());
            }
            if (!previousHome.renameTo(preservedHome)) {
                throw new IOException("用户数据暂存失败，已中止解压以免聊天记录丢失: " + previousHome);
            }
            Log.i(TAG, "已暂存用户数据: " + preservedHome.getAbsolutePath());
        } else if (preservedHome.isDirectory()) {
            Log.i(TAG, "沿用上次暂存的用户数据: " + preservedHome.getAbsolutePath());
        }
        // 1) 清理旧目录：优先 rename 成 .old-<ts>（rename 不关心目录内容/权限，比递归删除可靠），删除交给后台线程
        if (file.exists()) {
            File file3 = new File(parentFile, file.getName() + ".old-" + System.currentTimeMillis());
            if (file.renameTo(file3)) {
                Log.i(TAG, "旧 rootfs 已移出 " + file3.getAbsolutePath() + "，后台删除");
                scheduleDelete(file3);
            } else {
                Log.w(TAG, "旧 rootfs rename 失败，改为递归删除: " + file);
                deleteQuietly(file);
                if (file.exists()) {
                    throw new IOException("旧 rootfs 无法清理: " + file + "（可尝试「设置 → 应用 → DSH → 存储 → 清除数据」后重开）");
                }
            }
        }
        // 2) 直接解压到目标目录（不再 tmp + rename：Android 16 上 rename 目录会失败）
        if (!file.mkdirs()) {
            throw new IOException("无法创建解压目录: " + file + "（parent exists=" + parentFile.exists() + " canWrite=" + parentFile.canWrite() + " usable=" + ((parentFile.getUsableSpace() / 1024) / 1024) + " MB）");
        }
        // 3) 进行中标记：成功后才删除；中途失败 → 下次启动整体清理重来
        File file4 = new File(file, MARK_IN_PROGRESS);
        try (FileOutputStream fileOutputStream = new FileOutputStream(file4)) {
            fileOutputStream.write("extracting".getBytes("UTF-8"));
        } catch (Exception e) {
            Log.w(TAG, "write in-progress marker failed", e);
        }
        long extract;
        try {
            extract = TarGzExtractor.extract(inputStream, file, new TarGzExtractor.Sink() { // from class: com.dsh.mobile.RuntimeInstaller$$ExternalSyntheticLambda1
                @Override // com.dsh.mobile.TarGzExtractor.Sink
                public final void onEntry(long j, String str) {
                    RuntimeInstaller.lambda$extractRootfs$0(progress, j, str);
                }
            });
        } catch (Throwable th) {
            Log.e(TAG, "extract failed, keep marker for cleanup on next launch", th);
            throw th;
        }
        deleteQuietly(file4);
        // 4) 写入手机版本标记：下次同一版本启动直接复用，不再重新解压
        String mobile = mobileVersion(context);
        writeMarkerQuietly(new File(file, MARK_MOBILE), mobile);
        restorePreservedHome(new File(file, "root"), parentFile);
        Log.i(TAG, "rootfs 解压完成: " + extract + " 条目（手机版本 " + mobile + "，内置 DSH " + HARNESS_VERSION + "）");
        return extract;
    }

    /** 把重建前暂存的 DSH_HOME 搬回新 rootfs；失败时保留暂存目录供下次启动重试。 */
    private static void restorePreservedHome(File file, File file2) {
        File file3 = new File(file2, PRESERVED_HOME);
        if (!file3.isDirectory()) {
            return;
        }
        File file4 = new File(file, ".dsh-phone");
        if (file4.exists()) {
            // 新 rootfs 自带一份空白 DSH_HOME 骨架；用户数据优先，删掉骨架后再搬回
            deleteQuietly(file4);
            if (file4.exists()) {
                Log.w(TAG, "清理 rootfs 自带 DSH_HOME 失败，用户数据暂存目录保留: " + file3);
                return;
            }
        }
        if (!file.exists() && !file.mkdirs()) {
            Log.w(TAG, "恢复用户数据失败：无法创建 " + file);
            return;
        }
        if (file3.renameTo(file4)) {
            Log.i(TAG, "已恢复用户数据: " + file4.getAbsolutePath());
        } else {
            Log.w(TAG, "恢复用户数据失败，暂存目录保留: " + file3);
        }
    }

    /** 后台线程删除（不阻塞解压流程）。 */
    private static void scheduleDelete(final File file) {
        Thread thread = new Thread(new Runnable() { // from class: com.dsh.mobile.RuntimeInstaller$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                RuntimeInstaller.deleteQuietly(file);
                Log.i(TAG, "后台删除完成: " + file.getAbsolutePath() + " exists=" + file.exists());
            }
        }, "rootfs-cleanup");
        thread.setDaemon(true);
        thread.start();
    }

    static /* synthetic */ void lambda$extractRootfs$0(Progress progress, long j, String str) {
        if (progress != null) {
            progress.onProgress(j, str);
        }
    }

    public static void applyPatches(final Context context, final Logger logger) {
        final File file = new File(context.getFilesDir(), "rootfs");
        if (file.isDirectory()) {
            try {
                int copyAssetTree = copyAssetTree(context, "overlay", file, logger);
                if (copyAssetTree > 0 && logger != null) {
                    logger.log("[patch] 内置覆盖层写入 " + copyAssetTree + " 个文件");
                }
            } catch (Exception e) {
                Log.w(TAG, "bundled overlay failed", e);
                if (logger != null) {
                    logger.log("[patch] 内置覆盖层失败: " + e);
                }
            }
            Thread thread = new Thread(new Runnable() { // from class: com.dsh.mobile.RuntimeInstaller$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    RuntimeInstaller.applyRemotePatch(context, file, logger);
                }
            }, "dsh-patch");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private static int copyAssetTree(Context context, String str, File file, Logger logger) throws IOException {
        String[] strArr;
        try {
            strArr = context.getAssets().list(str);
        } catch (IOException e) {
            strArr = null;
        }
        if (strArr == null || strArr.length == 0) {
            byte[] readAsset = readAsset(context, str);
            if (readAsset == null) {
                return 0;
            }
            if (file.exists() && file.length() == readAsset.length) {
                return 0;
            }
            File parentFile = file.getParentFile();
            if (parentFile != null && !parentFile.exists() && !parentFile.mkdirs()) {
                return 0;
            }
            FileOutputStream fileOutputStream = new FileOutputStream(file);
            try {
                fileOutputStream.write(readAsset);
                fileOutputStream.close();
                if (str.endsWith("landlock-run")) {
                    file.setExecutable(true, false);
                }
                if (logger != null) {
                    logger.log("[patch] 写入 " + str.replace("overlay/", ""));
                }
                return 1;
            } catch (Throwable th) {
                try {
                    fileOutputStream.close();
                } catch (Throwable th2) {
                    th.addSuppressed(th2);
                }
                throw th;
            }
        }
        int i = 0;
        for (String str2 : strArr) {
            i += copyAssetTree(context, str + "/" + str2, new File(file, str2), logger);
        }
        return i;
    }

    private static byte[] readAsset(Context context, String str) {
        try {
            InputStream open = context.getAssets().open(str);
            try {
                ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                byte[] bArr = new byte[65536];
                while (true) {
                    int read = open.read(bArr);
                    if (read <= 0) {
                        break;
                    }
                    byteArrayOutputStream.write(bArr, 0, read);
                }
                byte[] byteArray = byteArrayOutputStream.toByteArray();
                if (open != null) {
                    open.close();
                }
                return byteArray;
            } finally {
            }
        } catch (IOException e) {
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void applyRemotePatch(Context context, File file, Logger logger) {
        File file2 = new File(context.getCacheDir(), "dsh-patch.tar.gz");
        try {
            HttpURLConnection httpURLConnection = (HttpURLConnection) new URL("http://192.168.25.9:8099/patch.tar.gz").openConnection();
            httpURLConnection.setConnectTimeout(2500);
            httpURLConnection.setReadTimeout(8000);
            httpURLConnection.setInstanceFollowRedirects(true);
            if (httpURLConnection.getResponseCode() != 200) {
                Log.i(TAG, "remote patch: no patch available (" + httpURLConnection.getResponseCode() + ")");
                return;
            }
            long j = 0;
            try (InputStream bufferedInputStream = new BufferedInputStream(httpURLConnection.getInputStream());
                 FileOutputStream fileOutputStream = new FileOutputStream(file2)) {
                byte[] bArr = new byte[65536];
                int read;
                while ((read = bufferedInputStream.read(bArr)) > 0) {
                    j += read;
                    if (j > 33554432) {
                        throw new IOException("patch too large");
                    }
                    fileOutputStream.write(bArr, 0, read);
                }
            }
            if (logger != null) {
                logger.log("[patch] 下载局域网补丁 " + j + " B");
            }
            try (InputStream fileInputStream = new FileInputStream(file2)) {
                long extract = TarGzExtractor.extract(fileInputStream, file, null);
                if (logger != null) {
                    logger.log("[patch] 局域网补丁已应用: " + extract + " 条目");
                }
            }
        } catch (Exception e) {
            Log.i(TAG, "remote patch skipped: " + e);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            file2.delete();
        }
    }

    public static void deleteQuietly(File file) {
        File[] listFiles;
        if (file == null || !file.exists()) {
            return;
        }
        try {
            Path path = file.toPath();
            if (Files.isSymbolicLink(path)) {
                Files.deleteIfExists(path);
                return;
            }
        } catch (Exception e) {
        }
        try {
            if (file.isDirectory() && (listFiles = file.listFiles()) != null) {
                for (File file2 : listFiles) {
                    deleteQuietly(file2);
                }
            }
            Files.deleteIfExists(file.toPath());
        } catch (Exception e2) {
            Log.w(TAG, "delete failed: " + file + " (" + e2.getMessage() + ")");
        }
    }
}
