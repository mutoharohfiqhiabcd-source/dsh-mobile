package com.dsh.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.dsh.mobile.MainActivity;
import com.dsh.mobile.ProotServer;
import com.dsh.mobile.RuntimeInstaller;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONObject;

/* loaded from: D:\1231\dsh-mobile\recover\classes.dex */
public class MainActivity extends Activity {
    private static final int REQ_PERMS = 1002;
    private static final int REQ_ROOTFS = 1001;
    private static final int REQ_FILE_CHOOSER = 1003;
    private static final String TAG = "DshMobile";
    /** 最新发布版本（Gitee，国内可直连）。 */
    private static final String RELEASE_API = "https://gitee.com/api/v5/repos/dsh-mobile/dsh-mobile/releases/latest";
    private static final String RELEASE_PAGE = "https://gitee.com/dsh-mobile/dsh-mobile/releases";
    private boolean versionChecked;
    private static ProotServer sServer;
    private static String sTokenUrl;
    private TextView btnFloat;
    private Button btnImport;
    private Button btnLog;
    private Button btnRetry;
    private Button btnTermux;
    private TextView hint;
    private volatile boolean importing;
    private LinearLayout overlay;
    private ProgressBar progress;
    private ProotServer server;
    private TextView statusText;
    private TextView title;
    private WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder logs = new StringBuilder();
    private ValueCallback<Uri[]> fileChooserCallback;

    public static void stopSharedServer() {
        ProotServer prootServer = sServer;
        if (prootServer != null) {
            prootServer.stop();
            sServer = null;
        }
        sTokenUrl = null;
    }

    @Override // android.app.Activity
    protected void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        setContentView(R.layout.activity_main);
        this.web = (WebView) findViewById(R.id.web);
        this.overlay = (LinearLayout) findViewById(R.id.overlay);
        this.title = (TextView) findViewById(R.id.title);
        this.statusText = (TextView) findViewById(R.id.status_text);
        this.hint = (TextView) findViewById(R.id.hint);
        this.progress = (ProgressBar) findViewById(R.id.progress);
        this.btnImport = (Button) findViewById(R.id.btn_import);
        this.btnRetry = (Button) findViewById(R.id.btn_retry);
        this.btnLog = (Button) findViewById(R.id.btn_log);
        this.btnTermux = (Button) findViewById(R.id.btn_termux);
        this.btnFloat = (TextView) findViewById(R.id.btn_float);
        setupWebView();
        requestStoragePermission();
        this.btnImport.setOnClickListener(new View.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda14
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.m10lambda$onCreate$0$comdshmobileMainActivity(view);
            }
        });
        this.btnRetry.setOnClickListener(new View.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda15
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.m11lambda$onCreate$1$comdshmobileMainActivity(view);
            }
        });
        this.btnLog.setOnClickListener(new View.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda16
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.m12lambda$onCreate$2$comdshmobileMainActivity(view);
            }
        });
        this.btnTermux.setOnClickListener(new View.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda17
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.m13lambda$onCreate$3$comdshmobileMainActivity(view);
            }
        });
        this.btnFloat.setOnClickListener(new View.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda18
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.m14lambda$onCreate$4$comdshmobileMainActivity(view);
            }
        });
        ProotServer prootServer = sServer;
        if (prootServer != null && prootServer.isRunning() && sTokenUrl != null) {
            m17lambda$startServer$16$comdshmobileMainActivity("检测到 DSH 已在后台运行，恢复界面");
            m17lambda$startServer$16$comdshmobileMainActivity(RuntimeInstaller.describeEnv(this));
            startDshService();
            onDshReady(sTokenUrl);
            return;
        }
        this.title.setText("DSH " + RuntimeInstaller.mobileVersionName(this));
        m17lambda$startServer$16$comdshmobileMainActivity("DSH Mobile " + RuntimeInstaller.mobileVersion(this)
                + " 启动（内置 DSH " + RuntimeInstaller.HARNESS_VERSION + "，文件权限：完全访问）");
        new Thread(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                RuntimeInstaller.cleanupStaleRuntimeDirs(MainActivity.this);
            }
        }, "stale-cleanup").start();
        m17lambda$startServer$16$comdshmobileMainActivity(RuntimeInstaller.describeEnv(this));
        m17lambda$startServer$16$comdshmobileMainActivity("bundledRootfs=" + RuntimeInstaller.hasBundledRootfs(this));
        // 上次解压被中断（闪退 / 系统杀进程 / 出错）→ 清理残留后重新解压
        if (RuntimeInstaller.hasInterruptedExtraction(getFilesDir())) {
            m17lambda$startServer$16$comdshmobileMainActivity("检测到上次 rootfs 解压未完成，清理残留后重新解压");
            RuntimeInstaller.deleteQuietly(new File(getFilesDir(), "rootfs"));
            if (RuntimeInstaller.hasInterruptedExtraction(getFilesDir())) {
                m17lambda$startServer$16$comdshmobileMainActivity("残留清理失败，请到系统设置里「清除数据」后重开 App");
                showImportUi("上次解压残留无法清理。\n\n请到「设置 → 应用 → DSH → 存储 → 清除数据」，然后重新打开 App。");
                return;
            }
        }
        if (runtimeReady()) {
            if (RuntimeInstaller.recoverPreservedHome(this)) {
                m17lambda$startServer$16$comdshmobileMainActivity("检测到上次没搬回的用户数据，已恢复到 DSH_HOME");
            }
            startServer();
        } else if (RuntimeInstaller.hasBundledRootfs(this)) {
            if (new File(getFilesDir(), "rootfs/etc/debian_version").exists()) {
                String recorded = RuntimeInstaller.runtimeMobileVersion(this);
                m17lambda$startServer$16$comdshmobileMainActivity(recorded == null
                        ? "检测到旧版运行时（没有手机版本标记），重新解压内置 rootfs（聊天记录会保留）…"
                        : "手机版本升级（运行时标记 " + recorded + " → 当前 " + RuntimeInstaller.mobileVersion(this)
                          + "），重新解压内置 rootfs（聊天记录会保留）…");
            }
            autoImportBundled();
        } else {
            showImportUi("首次使用：请先导入 rootfs 包");
        }
    }

    /* renamed from: lambda$onCreate$0$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m10lambda$onCreate$0$comdshmobileMainActivity(View view) {
        if (this.importing) {
            return;
        }
        if (RuntimeInstaller.hasBundledRootfs(this) && !runtimeReady()) {
            m17lambda$startServer$16$comdshmobileMainActivity("重试：重新解压内置 rootfs");
            autoImportBundled();
        } else {
            pickRootfs();
        }
    }

    /* renamed from: lambda$onCreate$1$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m11lambda$onCreate$1$comdshmobileMainActivity(View view) {
        if (this.importing) {
            return;
        }
        if (runtimeReady()) {
            RuntimeInstaller.recoverPreservedHome(this);
            startServer();
        } else if (RuntimeInstaller.hasBundledRootfs(this)) {
            m17lambda$startServer$16$comdshmobileMainActivity("重试：重新解压内置 rootfs");
            autoImportBundled();
        } else {
            showImportUi("还没有 rootfs，请先导入");
        }
    }

    /* renamed from: lambda$onCreate$2$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m12lambda$onCreate$2$comdshmobileMainActivity(View view) {
        showLogDialog();
    }

    /* renamed from: lambda$onCreate$3$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m13lambda$onCreate$3$comdshmobileMainActivity(View view) {
        openTermux();
    }

    /* renamed from: lambda$onCreate$4$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m14lambda$onCreate$4$comdshmobileMainActivity(View view) {
        showDevMenu();
    }

    /** 运行时是否就绪：按「手机版本」自检（同版本重启不重新解压）。 */
    private boolean runtimeReady() {
        RuntimeInstaller.adoptLegacyRuntimeIfPossible(this);
        return RuntimeInstaller.rootfsReady(this);
    }

    private void setupWebView() {
        WebSettings settings = this.web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(0);
        this.web.setBackgroundColor(-1);
        final String loadAsset = loadAsset("polyfill.js");
        final String loadAsset2 = loadAsset("instrument.js");
        this.web.addJavascriptInterface(new Bridge(), "DshNative");
        // DSH 里下载文件（blob:/http）→ 保存到手机「下载」目录
        this.web.setDownloadListener(new DownloadListener() { // from class: com.dsh.mobile.MainActivity.4
            @Override // android.webkit.DownloadListener
            public void onDownloadStart(String str, String str2, String str3, String str4, long j) {
                MainActivity.this.startDownload(str, str3, str4);
            }
        });
        this.web.setWebViewClient(new WebViewClient() { // from class: com.dsh.mobile.MainActivity.1
            @Override // android.webkit.WebViewClient
            public void onPageStarted(WebView webView, String str, Bitmap bitmap) {
                super.onPageStarted(webView, str, bitmap);
                String str2 = loadAsset;
                if (str2 != null && !str2.isEmpty()) {
                    webView.evaluateJavascript(loadAsset, null);
                }
                String str3 = loadAsset2;
                if (str3 != null && !str3.isEmpty()) {
                    webView.evaluateJavascript(loadAsset2, null);
                }
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[page] start " + str);
            }

            @Override // android.webkit.WebViewClient
            public void onPageFinished(WebView webView, String str) {
                super.onPageFinished(webView, str);
                String str2 = loadAsset;
                if (str2 != null && !str2.isEmpty()) {
                    webView.evaluateJavascript(loadAsset, null);
                }
                String str3 = loadAsset2;
                if (str3 != null && !str3.isEmpty()) {
                    webView.evaluateJavascript(loadAsset2, null);
                }
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[page] finished " + str);
            }

            @Override // android.webkit.WebViewClient
            public void onReceivedError(WebView webView, WebResourceRequest webResourceRequest, WebResourceError webResourceError) {
                super.onReceivedError(webView, webResourceRequest, webResourceError);
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[web-error] " + webResourceRequest.getUrl() + " : " + ((Object) webResourceError.getDescription()) + " (code " + webResourceError.getErrorCode() + ")");
            }

            @Override // android.webkit.WebViewClient
            public void onReceivedHttpError(WebView webView, WebResourceRequest webResourceRequest, WebResourceResponse webResourceResponse) {
                super.onReceivedHttpError(webView, webResourceRequest, webResourceResponse);
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[http-error] " + webResourceRequest.getUrl() + " : " + webResourceResponse.getStatusCode());
            }
        });
        this.web.setWebChromeClient(new AnonymousClass2());
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(this.web, true);
    }

    /* renamed from: com.dsh.mobile.MainActivity$2, reason: invalid class name */
    class AnonymousClass2 extends WebChromeClient {
        AnonymousClass2() {
        }

        @Override // android.webkit.WebChromeClient
        public void onPermissionRequest(final PermissionRequest permissionRequest) {
            MainActivity.this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$2$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    permissionRequest.grant(permissionRequest.getResources());
                }
            });
        }

        @Override // android.webkit.WebChromeClient
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> valueCallback, FileChooserParams fileChooserParams) {
            if (MainActivity.this.fileChooserCallback != null) {
                MainActivity.this.fileChooserCallback.onReceiveValue(null);
            }
            MainActivity.this.fileChooserCallback = valueCallback;
            Intent intent;
            try {
                intent = fileChooserParams.createIntent();
            } catch (Exception e) {
                intent = new Intent("android.intent.action.GET_CONTENT");
                intent.addCategory("android.intent.category.OPENABLE");
                intent.setType("*/*");
                intent.putExtra("android.intent.extra.ALLOW_MULTIPLE", true);
            }
            try {
                MainActivity.this.startActivityForResult(intent, REQ_FILE_CHOOSER);
                return true;
            } catch (Exception e2) {
                MainActivity.this.fileChooserCallback = null;
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[file] 打开文件选择器失败: " + e2);
                return false;
            }
        }

        @Override // android.webkit.WebChromeClient
        public boolean onConsoleMessage(ConsoleMessage consoleMessage) {
            MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[js] " + consoleMessage.messageLevel() + ": " + consoleMessage.message() + " @" + consoleMessage.sourceId() + ":" + consoleMessage.lineNumber());
            return true;
        }
    }

    private String loadAsset(String str) {
        try {
            InputStream open = getAssets().open(str);
            try {
                ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                byte[] bArr = new byte[8192];
                while (true) {
                    int read = open.read(bArr);
                    if (read <= 0) {
                        break;
                    }
                    byteArrayOutputStream.write(bArr, 0, read);
                }
                String byteArrayOutputStream2 = byteArrayOutputStream.toString("UTF-8");
                if (open != null) {
                    open.close();
                }
                return byteArrayOutputStream2;
            } finally {
            }
        } catch (Exception e) {
            Log.w(TAG, "load asset failed: " + str, e);
            return null;
        }
    }

    private void requestStoragePermission() {
        if (checkSelfPermission("android.permission.READ_EXTERNAL_STORAGE") == 0) {
            m17lambda$startServer$16$comdshmobileMainActivity("存储权限: 已授予");
            m17lambda$startServer$16$comdshmobileMainActivity("[files] " + storageStatus().replace('\n', ' '));
        } else {
            m17lambda$startServer$16$comdshmobileMainActivity("存储权限: 未授予，请求中…");
            requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE"}, REQ_PERMS);
        }
    }

    /** 手机文件访问状态（启动日志 + 控制台「文件权限」里展示）。 */
    private String storageStatus() {
        File sdcard = new File("/sdcard");
        File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        boolean granted = checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") == 0;
        return "运行时权限: " + (granted ? "已授予 ✅" : "未授予 ❌") + "\n"
                + "/sdcard 存在=" + sdcard.exists() + " 可读=" + sdcard.canRead() + " 可写=" + sdcard.canWrite() + "\n"
                + "下载目录: " + downloads.getAbsolutePath() + " 可写=" + downloads.canWrite() + "\n"
                + "Agent 文件权限: 完全访问（danger-full-access，可读写手机任意文件，默认不弹审批）\n"
                + "手机文件路径（App 内）: /sdcard  =  手机「内部存储」";
    }

    private void showStorageDialog() {
        new AlertDialog.Builder(this).setTitle("文件权限与存储状态").setMessage(storageStatus()
                + "\n\n如果 /sdcard 不可读写：\n设置 → 应用 → DSH → 权限 → 文件与媒体 → 允许管理所有文件。")
                .setPositiveButton("重新申请权限", new DialogInterface.OnClickListener() { // from class: com.dsh.mobile.MainActivity.5
                    @Override // android.content.DialogInterface.OnClickListener
                    public void onClick(DialogInterface dialogInterface, int i) {
                        MainActivity.this.requestStoragePermission();
                    }
                })
                .setNeutralButton("应用设置", new DialogInterface.OnClickListener() { // from class: com.dsh.mobile.MainActivity.6
                    @Override // android.content.DialogInterface.OnClickListener
                    public void onClick(DialogInterface dialogInterface, int i) {
                        MainActivity.this.openAppSettings();
                    }
                })
                .setNegativeButton("关闭", (DialogInterface.OnClickListener) null).show();
    }

    private void openAppSettings() {
        try {
            Intent intent = new Intent("android.settings.APPLICATION_DETAILS_SETTINGS");
            intent.setData(Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "打不开应用设置: " + e.getMessage(), 1).show();
        }
    }

    private static String safeFileName(String str) {
        String replace = (str == null ? "dsh-file" : str.replace('/', '_').replace('\\', '_').replace(':', '_')).trim();
        return replace.isEmpty() ? "dsh-file" : replace;
    }

    /** 下载：blob:/data: 在页面里读成 base64 再落盘；http(s) 交给系统下载管理器。 */
    private void startDownload(String str, String str2, String str3) {
        if (str == null || str.isEmpty()) {
            return;
        }
        final String downloadName = safeFileName(URLUtil.guessFileName(str, str2, str3));
        if (str.startsWith("data:")) {
            saveDataUrl(downloadName, str);
            return;
        }
        if (str.startsWith("blob:")) {
            if (this.web == null) {
                return;
            }
            this.web.evaluateJavascript("(function(){fetch(" + JSONObject.quote(str) + ").then(function(r){return r.blob()})"
                    + ".then(function(b){var fr=new FileReader();fr.onload=function(){try{DshNative.saveBlob(" + JSONObject.quote(downloadName)
                    + ",String(fr.result));}catch(e){DshNative.log('saveBlob error '+e)}};fr.readAsDataURL(b);})"
                    + ".catch(function(e){DshNative.log('blob read failed: '+e)});})();", null);
            m17lambda$startServer$16$comdshmobileMainActivity("[download] blob 提取中: " + downloadName);
            return;
        }
        try {
            DownloadManager.Request request = new DownloadManager.Request(Uri.parse(str));
            if (str3 != null && !str3.isEmpty()) {
                request.setMimeType(str3);
            }
            String cookie = CookieManager.getInstance().getCookie(str);
            if (cookie != null) {
                request.addRequestHeader("Cookie", cookie);
            }
            request.setTitle(downloadName);
            request.setDescription("DSH Mobile");
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, downloadName);
            DownloadManager downloadManager = (DownloadManager) getSystemService("download");
            if (downloadManager == null) {
                throw new IOException("系统下载服务不可用");
            }
            downloadManager.enqueue(request);
            m17lambda$startServer$16$comdshmobileMainActivity("[download] 开始下载: " + downloadName);
            Toast.makeText(this, "开始下载：" + downloadName, 1).show();
        } catch (Exception e) {
            m17lambda$startServer$16$comdshmobileMainActivity("[download] 失败: " + e);
            Toast.makeText(this, "下载失败：" + e.getMessage(), 1).show();
        }
    }

    /** 把字节写进手机「下载」目录，返回绝对路径；失败返回 null。 */
    private String saveBytesToDownloads(String str, byte[] bArr) {
        try {
            File externalStoragePublicDirectory = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (!externalStoragePublicDirectory.exists()) {
                externalStoragePublicDirectory.mkdirs();
            }
            File file = new File(externalStoragePublicDirectory, str);
            FileOutputStream fileOutputStream = new FileOutputStream(file);
            fileOutputStream.write(bArr);
            fileOutputStream.close();
            return file.getAbsolutePath();
        } catch (Exception e) {
            m17lambda$startServer$16$comdshmobileMainActivity("[download] 写入失败: " + e);
            return null;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void saveDataUrl(final String str, String str2) {
        try {
            int indexOf = str2.indexOf(',');
            if (indexOf < 0) {
                throw new IOException("data URL 格式无效");
            }
            String lowerCase = str2.substring(5, indexOf).toLowerCase();
            String substring = str2.substring(indexOf + 1);
            byte[] decode = lowerCase.contains(";base64") ? Base64.decode(substring, Base64.DEFAULT) : Uri.decode(substring).getBytes("UTF-8");
            final String saveBytesToDownloads = saveBytesToDownloads(str, decode);
            m17lambda$startServer$16$comdshmobileMainActivity("[download] 已保存 " + saveBytesToDownloads + " (" + decode.length + " B)");
            this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity.7
                @Override // java.lang.Runnable
                public final void run() {
                    Toast.makeText(MainActivity.this, saveBytesToDownloads != null ? "已保存到 下载/" + str : "保存失败", 1).show();
                }
            });
        } catch (Exception e) {
            m17lambda$startServer$16$comdshmobileMainActivity("[download] data URL 失败: " + e);
        }
    }

    @Override // android.app.Activity
    public void onRequestPermissionsResult(int i, String[] strArr, int[] iArr) {
        super.onRequestPermissionsResult(i, strArr, iArr);
        if (i == REQ_PERMS) {
            boolean z = false;
            if (iArr.length > 0 && iArr[0] == 0) {
                z = true;
            }
            m17lambda$startServer$16$comdshmobileMainActivity("存储权限: " + (z ? "已授予 ✅ /sdcard 可读写" : "被拒绝"));
            m17lambda$startServer$16$comdshmobileMainActivity("[files] " + storageStatus().replace('\n', ' '));
            Toast.makeText(this, z ? "存储权限已授予：DSH 可以访问手机文件" : "未授予存储权限：DSH 无法访问手机文件", 1).show();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void showImportUi(String str) {
        this.overlay.setVisibility(0);
        this.web.setVisibility(8);
        this.btnFloat.setVisibility(8);
        this.title.setText("DSH");
        this.statusText.setText(str);
        this.hint.setText("首次使用：把手机里的 dsh-rootfs.tar.gz 导入即可（Termux 里跑 make-rootfs.sh 生成）。\n导入后 App 自带运行时，不需要 Termux，也不需要电脑。");
        this.progress.setVisibility(8);
        this.btnImport.setVisibility(0);
        this.btnImport.setText(RuntimeInstaller.hasBundledRootfs(this) ? "重试解压内置 rootfs" : "导入 rootfs 包");
        this.btnRetry.setText("重试");
        this.btnRetry.setVisibility(0);
        this.btnLog.setVisibility(0);
        this.btnTermux.setVisibility(0);
    }

    private void showBusy(String str) {
        this.overlay.setVisibility(0);
        this.web.setVisibility(8);
        this.btnFloat.setVisibility(8);
        this.statusText.setText(str);
        this.hint.setText("");
        this.progress.setVisibility(0);
        this.btnImport.setVisibility(8);
        this.btnRetry.setVisibility(8);
        this.btnLog.setVisibility(0);
        this.btnTermux.setVisibility(8);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void onDshReady(String str) {
        m17lambda$startServer$16$comdshmobileMainActivity("检测到服务地址: " + str);
        this.overlay.setVisibility(8);
        this.web.setVisibility(0);
        this.btnFloat.setVisibility(0);
        this.web.loadUrl(str);
        if (!this.versionChecked) {
            this.versionChecked = true;
            checkUpdate(true);
        }
    }

    public class Bridge {
        public Bridge() {
        }

        @JavascriptInterface
        public void log(String str) {
            MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("[web] " + str);
        }

        /** 页面把 blob 文件读成 data: URL 后交给这里保存（DSH 生成的文件下载）。 */
        @JavascriptInterface
        public void saveBlob(final String str, final String str2) {
            new Thread(new Runnable() { // from class: com.dsh.mobile.MainActivity.Bridge.1
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.this.saveDataUrl(str, str2);
                }
            }, "dsh-save-blob").start();
        }
    }

    private void showDevMenu() {
        new AlertDialog.Builder(this).setTitle("DSH 控制台").setItems(new String[]{"查看日志", "复制日志", "版本自检 / 检查更新", "文件权限与存储状态", "重新申请存储权限", "打开应用设置", "重启 DSH", "清理残留 DSH 进程", "重新加载页面", "停止 DSH 并退出"}, new DialogInterface.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda13
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                MainActivity.this.m15lambda$showDevMenu$5$comdshmobileMainActivity(dialogInterface, i);
            }
        }).setNegativeButton("关闭", (DialogInterface.OnClickListener) null).show();
    }

    /* renamed from: lambda$showDevMenu$5$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m15lambda$showDevMenu$5$comdshmobileMainActivity(DialogInterface dialogInterface, int i) {
        switch (i) {
            case 0:
                showLogDialog();
                break;
            case 1:
                copyLogToClipboard();
                break;
            case 2:
                showVersionDialog();
                break;
            case 3:
                showStorageDialog();
                break;
            case 4:
                requestStoragePermission();
                break;
            case 5:
                openAppSettings();
                break;
            case 6:
                restartServer();
                break;
            case 7:
                cleanupOrphanRuntime();
                break;
            case 8:
                this.web.reload();
                break;
            case 9:
                stopAndExit();
                break;
        }
    }

    private void copyLogToClipboard() {
        ((ClipboardManager) getSystemService("clipboard")).setPrimaryClip(ClipData.newPlainText("dsh-log", this.logs.toString()));
        Toast.makeText(this, "日志已复制到剪贴板（" + this.logs.length() + " 字符）", 1).show();
    }

    private void restartServer() {
        m17lambda$startServer$16$comdshmobileMainActivity("手动重启 DSH…");
        final ProotServer prootServer = this.server;
        this.server = null;
        sServer = null;
        sTokenUrl = null;
        stopDshService();
        this.web.loadUrl("about:blank");
        showBusy("正在重启 DSH…");
        // 停止要杀进程树、等 3080 空出来，放到后台线程，避免卡住界面
        new Thread(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda5
            @Override // java.lang.Runnable
            public void run() {
                if (prootServer != null) {
                    prootServer.stop();
                }
                ui.postDelayed(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        MainActivity.this.startServer();
                    }
                }, 300L);
            }
        }, "restart-server").start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startDshService() {
        try {
            startForegroundService(new Intent(this, (Class<?>) DshService.class).setAction(DshService.ACTION_START));
        } catch (Exception e) {
            m17lambda$startServer$16$comdshmobileMainActivity("前台服务启动失败: " + e);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void stopDshService() {
        try {
            stopService(new Intent(this, (Class<?>) DshService.class));
        } catch (Exception e) {
        }
    }

    private void stopAndExit() {
        m17lambda$startServer$16$comdshmobileMainActivity("用户请求停止 DSH");
        stopSharedServer();
        stopDshService();
        finish();
    }

    private void pickRootfs() {
        Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
        intent.addCategory("android.intent.category.OPENABLE");
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_ROOTFS);
        } catch (Exception e) {
            Toast.makeText(this, "没有文件选择器: " + e.getMessage(), 1).show();
        }
    }

    @Override // android.app.Activity
    protected void onActivityResult(int i, int i2, Intent intent) {
        Uri data;
        super.onActivityResult(i, i2, intent);
        if (i == REQ_FILE_CHOOSER) {
            ValueCallback<Uri[]> valueCallback = this.fileChooserCallback;
            this.fileChooserCallback = null;
            if (valueCallback != null) {
                valueCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(i2, intent));
            }
            return;
        }
        if (i != REQ_ROOTFS || i2 != -1 || intent == null || (data = intent.getData()) == null) {
            return;
        }
        importRootfs(data);
    }

    private void autoImportBundled() {
        if (this.importing) {
            return;
        }
        this.importing = true;
        showBusy("正在解压内置 rootfs（一次性，5-15 分钟，请不要锁屏）…");
        new Thread(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda19
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.m0lambda$autoImportBundled$10$comdshmobileMainActivity();
            }
        }, "rootfs-bundled").start();
    }

    /* renamed from: lambda$autoImportBundled$10$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m0lambda$autoImportBundled$10$comdshmobileMainActivity() {
        try {
            m17lambda$startServer$16$comdshmobileMainActivity("开始解压内置 rootfs → " + new File(getFilesDir(), "rootfs"));
            RuntimeInstaller.installBinaries(this);
            final long extractRootfs = RuntimeInstaller.extractRootfs(this, RuntimeInstaller.openBundledRootfs(this), new File(getFilesDir(), "rootfs"), new RuntimeInstaller.Progress() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda6
                @Override // com.dsh.mobile.RuntimeInstaller.Progress
                public final void onProgress(long j, String str) {
                    MainActivity.this.m2lambda$autoImportBundled$7$comdshmobileMainActivity(j, str);
                }
            });
            this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda7
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.this.m3lambda$autoImportBundled$8$comdshmobileMainActivity(extractRootfs);
                }
            });
        } catch (Throwable th) {
            Log.e(TAG, "bundled import failed", th);
            describeThrowable(th);
            this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda8
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.this.m4lambda$autoImportBundled$9$comdshmobileMainActivity(th);
                }
            });
        }
    }

    /* renamed from: lambda$autoImportBundled$7$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m2lambda$autoImportBundled$7$comdshmobileMainActivity(final long j, final String str) {
        this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda20
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.m1lambda$autoImportBundled$6$comdshmobileMainActivity(j, str);
            }
        });
    }

    /* renamed from: lambda$autoImportBundled$6$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m1lambda$autoImportBundled$6$comdshmobileMainActivity(long j, String str) {
        this.statusText.setText("已解压 " + j + " 个文件…\n" + str);
    }

    /* renamed from: lambda$autoImportBundled$8$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m3lambda$autoImportBundled$8$comdshmobileMainActivity(long j) {
        this.importing = false;
        m17lambda$startServer$16$comdshmobileMainActivity("内置 rootfs 解压完成，共 " + j + " 个条目");
        startServer();
    }

    /* renamed from: lambda$autoImportBundled$9$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m4lambda$autoImportBundled$9$comdshmobileMainActivity(Throwable th) {
        this.importing = false;
        m17lambda$startServer$16$comdshmobileMainActivity("内置 rootfs 解压失败: " + th);
        for (StackTraceElement stackTraceElement : th.getStackTrace()) {
            m17lambda$startServer$16$comdshmobileMainActivity("  at " + stackTraceElement);
        }
        m17lambda$startServer$16$comdshmobileMainActivity(RuntimeInstaller.describeEnv(this));
        showImportUi("内置 rootfs 解压失败：\n" + th.getMessage() + "\n\n点「查看日志」→「复制全部」发给开发者");
    }

    private static String describeThrowable(Throwable th) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; th != null && i < 6; i++) {
            sb.append(th.getClass().getSimpleName()).append(": ").append(th.getMessage()).append('\n');
            th = th.getCause();
        }
        return sb.toString();
    }

    private void importRootfs(final Uri uri) {
        if (this.importing) {
            return;
        }
        this.importing = true;
        showBusy("正在解压 rootfs（1-2 GB，可能需要 5-15 分钟，请不要锁屏）…");
        new Thread(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda4
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.m9lambda$importRootfs$15$comdshmobileMainActivity(uri);
            }
        }, "rootfs-import").start();
    }

    /* renamed from: lambda$importRootfs$15$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m9lambda$importRootfs$15$comdshmobileMainActivity(Uri uri) {
        try {
            RuntimeInstaller.installBinaries(this);
            InputStream openInputStream = getContentResolver().openInputStream(uri);
            if (openInputStream == null) {
                throw new IOException("无法打开文件");
            }
            final long extractRootfs = RuntimeInstaller.extractRootfs(this, openInputStream, new File(getFilesDir(), "rootfs"), new RuntimeInstaller.Progress() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda1
                @Override // com.dsh.mobile.RuntimeInstaller.Progress
                public final void onProgress(long j, String str) {
                    MainActivity.this.m6lambda$importRootfs$12$comdshmobileMainActivity(j, str);
                }
            });
            openInputStream.close();
            this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda2
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.this.m7lambda$importRootfs$13$comdshmobileMainActivity(extractRootfs);
                }
            });
        } catch (Exception e) {
            Log.e(TAG, "import failed", e);
            this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda3
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.this.m8lambda$importRootfs$14$comdshmobileMainActivity(e);
                }
            });
        }
    }

    /* renamed from: lambda$importRootfs$11$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m5lambda$importRootfs$11$comdshmobileMainActivity(long j, String str) {
        this.statusText.setText("已解压 " + j + " 个文件…\n" + str);
    }

    /* renamed from: lambda$importRootfs$12$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m6lambda$importRootfs$12$comdshmobileMainActivity(final long j, final String str) {
        this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda10
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.m5lambda$importRootfs$11$comdshmobileMainActivity(j, str);
            }
        });
    }

    /* renamed from: lambda$importRootfs$13$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m7lambda$importRootfs$13$comdshmobileMainActivity(long j) {
        this.importing = false;
        m17lambda$startServer$16$comdshmobileMainActivity("rootfs 解压完成，共 " + j + " 个条目");
        startServer();
    }

    /* renamed from: lambda$importRootfs$14$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m8lambda$importRootfs$14$comdshmobileMainActivity(Exception exc) {
        this.importing = false;
        m17lambda$startServer$16$comdshmobileMainActivity("导入失败: " + exc);
        showImportUi("导入失败：" + exc.getMessage());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startServer() {
        ProotServer prootServer = this.server;
        if (prootServer != null && prootServer.isRunning()) {
            return;
        }
        showBusy("正在启动 DSH（proot → Debian → node）…");
        // 启动前要清理残留进程、等 3080 空出来，放到后台线程，避免卡住界面
        new Thread(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public void run() {
                try {
                    RuntimeInstaller.installBinaries(MainActivity.this);
                    try {
                        RuntimeInstaller.applyPatches(MainActivity.this, new RuntimeInstaller.Logger() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda20
                            @Override // com.dsh.mobile.RuntimeInstaller.Logger
                            public final void log(String str) {
                                MainActivity.this.m18lambda$startServer$17$comdshmobileMainActivity(str);
                            }
                        });
                    } catch (Exception e) {
                        m17lambda$startServer$16$comdshmobileMainActivity("补丁应用失败: " + e);
                    }
                    final ProotServer prootServer2 = new ProotServer();
                    MainActivity.this.server = prootServer2;
                    sServer = prootServer2;
                    try {
                        prootServer2.start(MainActivity.this, new AnonymousClass3());
                    } catch (final Exception e2) {
                        Log.e(TAG, "start failed", e2);
                        m17lambda$startServer$16$comdshmobileMainActivity("启动失败: " + e2);
                        ui.post(new Runnable() {
                            @Override // java.lang.Runnable
                            public void run() {
                                showImportUi("启动失败：" + e2.getMessage()
                                        + "\n\n如果提示 3080 端口被占用：到「设置 → 应用 → DSH → 强行停止」后重开 App（v5.2 起会自动清理残留进程）。");
                            }
                        });
                    }
                } catch (final Exception e3) {
                    m17lambda$startServer$16$comdshmobileMainActivity("运行时安装失败: " + e3);
                    ui.post(new Runnable() {
                        @Override // java.lang.Runnable
                        public void run() {
                            showImportUi("运行时安装失败：" + e3.getMessage());
                        }
                    });
                }
            }
        }, "dsh-start").start();
    }

    /* renamed from: lambda$startServer$17$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m18lambda$startServer$17$comdshmobileMainActivity(final String str) {
        this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda9
            @Override // java.lang.Runnable
            public final void run() {
                MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity(str);
            }
        });
    }

    /* renamed from: com.dsh.mobile.MainActivity$3, reason: invalid class name */
    class AnonymousClass3 implements ProotServer.Listener {
        AnonymousClass3() {
        }

        /* renamed from: lambda$onLog$0$com-dsh-mobile-MainActivity$3, reason: not valid java name */
        /* synthetic */ void m20lambda$onLog$0$comdshmobileMainActivity$3(String str) {
            MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity(str);
        }

        @Override // com.dsh.mobile.ProotServer.Listener
        public void onLog(final String str) {
            MainActivity.this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$3$$ExternalSyntheticLambda2
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.AnonymousClass3.this.m20lambda$onLog$0$comdshmobileMainActivity$3(str);
                }
            });
        }

        @Override // com.dsh.mobile.ProotServer.Listener
        public void onReady(final String str) {
            String unused = MainActivity.sTokenUrl = str;
            MainActivity.this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$3$$ExternalSyntheticLambda1
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.AnonymousClass3.this.m21lambda$onReady$1$comdshmobileMainActivity$3(str);
                }
            });
        }

        /* renamed from: lambda$onReady$1$com-dsh-mobile-MainActivity$3, reason: not valid java name */
        /* synthetic */ void m21lambda$onReady$1$comdshmobileMainActivity$3(String str) {
            MainActivity.this.startDshService();
            MainActivity.this.onDshReady(str);
        }

        @Override // com.dsh.mobile.ProotServer.Listener
        public void onExit(final int i) {
            MainActivity.this.ui.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$3$$ExternalSyntheticLambda0
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.AnonymousClass3.this.m19lambda$onExit$2$comdshmobileMainActivity$3(i);
                }
            });
        }

        /* renamed from: lambda$onExit$2$com-dsh-mobile-MainActivity$3, reason: not valid java name */
        /* synthetic */ void m19lambda$onExit$2$comdshmobileMainActivity$3(int i) {
            MainActivity.this.m17lambda$startServer$16$comdshmobileMainActivity("DSH 进程退出，退出码 " + i);
            MainActivity.this.stopDshService();
            if (MainActivity.this.web.getVisibility() != 0) {
                MainActivity.this.showImportUi("DSH 启动失败（退出码 " + i + "）\n点「查看日志」复制日志发给开发者");
            } else {
                Toast.makeText(MainActivity.this, "DSH 已停止（退出码 " + i + "）", 1).show();
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    /* renamed from: appendLog, reason: merged with bridge method [inline-methods] */
    public void m17lambda$startServer$16$comdshmobileMainActivity(String str) {
        this.logs.append(str).append('\n');
        if (this.logs.length() > 200000) {
            StringBuilder sb = this.logs;
            sb.delete(0, sb.length() - 150000);
        }
        Log.i(TAG, str);
    }

    private void showLogDialog() {
        TextView textView = new TextView(this);
        textView.setText(this.logs.length() == 0 ? "(暂无日志)" : this.logs.toString());
        textView.setTextSize(9.0f);
        textView.setTypeface(Typeface.MONOSPACE);
        textView.setTextIsSelectable(true);
        final ScrollView scrollView = new ScrollView(this);
        scrollView.addView(textView);
        new AlertDialog.Builder(this).setTitle("运行日志").setView(scrollView).setPositiveButton("复制全部", new DialogInterface.OnClickListener() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda11
            @Override // android.content.DialogInterface.OnClickListener
            public final void onClick(DialogInterface dialogInterface, int i) {
                MainActivity.this.m16lambda$showLogDialog$18$comdshmobileMainActivity(dialogInterface, i);
            }
        }).setNegativeButton("关闭", (DialogInterface.OnClickListener) null).create().show();
        scrollView.post(new Runnable() { // from class: com.dsh.mobile.MainActivity$$ExternalSyntheticLambda12
            @Override // java.lang.Runnable
            public final void run() {
                scrollView.fullScroll(130);
            }
        });
    }

    /* renamed from: lambda$showLogDialog$18$com-dsh-mobile-MainActivity, reason: not valid java name */
    /* synthetic */ void m16lambda$showLogDialog$18$comdshmobileMainActivity(DialogInterface dialogInterface, int i) {
        ((ClipboardManager) getSystemService("clipboard")).setPrimaryClip(ClipData.newPlainText("dsh-log", this.logs.toString()));
        Toast.makeText(this, "已复制到剪贴板", 0).show();
    }

    /** 版本自检：手机版本 + 运行时状态（不依赖 DSH 版本）。 */
    private void showVersionDialog() {
        String message = RuntimeInstaller.describeRuntime(this)
                + "\n\n最新发布版本需要联网检查；下载/发布页在 " + RELEASE_PAGE;
        new AlertDialog.Builder(this)
                .setTitle("版本自检")
                .setMessage(message)
                .setPositiveButton("检查更新", new DialogInterface.OnClickListener() {
                    @Override // android.content.DialogInterface.OnClickListener
                    public void onClick(DialogInterface dialogInterface, int i) {
                        checkUpdate(false);
                    }
                })
                .setNeutralButton("打开发布页", new DialogInterface.OnClickListener() {
                    @Override // android.content.DialogInterface.OnClickListener
                    public void onClick(DialogInterface dialogInterface, int i) {
                        openReleasePage();
                    }
                })
                .setNegativeButton("关闭", (DialogInterface.OnClickListener) null)
                .show();
    }

    private void openReleasePage() {
        try {
            startActivity(new Intent("android.intent.action.VIEW", Uri.parse(RELEASE_PAGE)));
        } catch (Exception e) {
            Toast.makeText(this, "打不开浏览器: " + e.getMessage(), 0).show();
        }
    }

    /** 联网检查最新发布版本（silent=true 时只在有新版本时弹窗）。 */
    private void checkUpdate(final boolean silent) {
        new Thread(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                String remoteTag = null;
                String error = null;
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(RELEASE_API).openConnection();
                    conn.setConnectTimeout(6000);
                    conn.setReadTimeout(8000);
                    conn.setRequestProperty("Accept", "application/json");
                    conn.setRequestProperty("User-Agent", "DSH-Mobile");
                    int code = conn.getResponseCode();
                    if (code == 200) {
                        InputStream in = conn.getInputStream();
                        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                        byte[] chunk = new byte[8192];
                        int read;
                        while ((read = in.read(chunk)) > 0) {
                            buffer.write(chunk, 0, read);
                        }
                        in.close();
                        remoteTag = new JSONObject(buffer.toString("UTF-8")).optString("tag_name", null);
                    } else {
                        error = "HTTP " + code;
                    }
                } catch (Exception e) {
                    error = e.getClass().getSimpleName() + ": " + e.getMessage();
                } finally {
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
                final String tag = remoteTag;
                final String failure = error;
                ui.post(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        if (tag == null || tag.isEmpty()) {
                            m17lambda$startServer$16$comdshmobileMainActivity("[version] 检查更新失败: " + failure);
                            if (!silent) {
                                Toast.makeText(MainActivity.this, "检查更新失败：" + failure, 0).show();
                            }
                            return;
                        }
                        String localName = RuntimeInstaller.mobileVersionName(MainActivity.this);
                        m17lambda$startServer$16$comdshmobileMainActivity("[version] 手机版本 " + RuntimeInstaller.mobileVersion(MainActivity.this) + "，最新发布 " + tag);
                        if (isNewerVersion(tag, localName)) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("发现新版本 " + tag)
                                    .setMessage("当前手机版本 " + localName + "，最新发布 " + tag
                                            + "。\n\n到发布页下载新 APK 覆盖安装即可，聊天记录会保留。")
                                    .setPositiveButton("打开发布页", new DialogInterface.OnClickListener() {
                                        @Override // android.content.DialogInterface.OnClickListener
                                        public void onClick(DialogInterface dialogInterface, int i) {
                                            openReleasePage();
                                        }
                                    })
                                    .setNegativeButton("稍后", (DialogInterface.OnClickListener) null)
                                    .show();
                        } else if (!silent) {
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("已是最新")
                                    .setMessage("当前手机版本 " + RuntimeInstaller.mobileVersion(MainActivity.this) + "，最新发布 " + tag + "。")
                                    .setPositiveButton("关闭", (DialogInterface.OnClickListener) null)
                                    .show();
                        }
                    }
                });
            }
        }, "version-check").start();
    }

    /** 版本号比较：remote 比 local 新返回 true（如 v5.1 > 5.0）。 */
    private static boolean isNewerVersion(String remote, String local) {
        int[] a = parseVersionParts(remote);
        int[] b = parseVersionParts(local);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) {
                return x > y;
            }
        }
        return false;
    }

    private static int[] parseVersionParts(String text) {
        if (text == null) {
            return new int[0];
        }
        String value = text.trim();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        String[] parts = value.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i].trim());
            } catch (Exception e) {
                out[i] = 0;
            }
        }
        return out;
    }

    /** 手动清理上次异常退出留下的 DSH/proot 残留进程（会释放 3080 端口）。 */
    private void cleanupOrphanRuntime() {
        new Thread(new Runnable() {
            @Override // java.lang.Runnable
            public void run() {
                final int killed = ProotServer.killOrphanRuntime(getFilesDir());
                ui.post(new Runnable() {
                    @Override // java.lang.Runnable
                    public void run() {
                        m17lambda$startServer$16$comdshmobileMainActivity("[proc] 手动清理残留 DSH 进程 " + killed + " 个");
                        Toast.makeText(MainActivity.this, killed > 0 ? ("已清理 " + killed + " 个残留进程，可以重启 DSH 了") : "没有发现残留 DSH 进程", 0).show();
                    }
                });
            }
        }, "kill-orphan").start();
    }

    private void openTermux() {
        try {
            Intent launchIntentForPackage = getPackageManager().getLaunchIntentForPackage("com.termux");
            if (launchIntentForPackage != null) {
                launchIntentForPackage.addFlags(268435456);
                startActivity(launchIntentForPackage);
                Toast.makeText(this, "在 Termux 里运行 bash ~/dsh-app.sh", 1).show();
                return;
            }
        } catch (Exception e) {
        }
        Toast.makeText(this, "没找到 Termux", 1).show();
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        if (this.web.getVisibility() == 0 && this.web.canGoBack()) {
            this.web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override // android.app.Activity
    protected void onPause() {
        super.onPause();
        CookieManager.getInstance().flush();
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        try {
            WebView webView = this.web;
            if (webView != null) {
                webView.loadUrl("about:blank");
                this.web.destroy();
            }
        } catch (Exception e) {
        }
        super.onDestroy();
    }
}
