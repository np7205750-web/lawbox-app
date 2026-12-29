package com.lawbox.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * 更新流程：查 Release → 下载 APK → 校验签名 → 要「安装未知应用」权限 → 交给系统安装器。
 *
 * 三道关，少一道用户就可能被塞进假冒安装包：
 *  1) 只认 GitHub 官方 release 地址；
 *  2) 下载完先算 APK 签名证书的 SHA-256，与写死在代码里的官方指纹比对，不一致立即删包并弹窗；
 *  3) Android 8 起系统还会拦「安装未知应用」，先引导开启，从设置页返回后自动接着装。
 */
final class UpdateChecker {

    static final String REPO = "https://github.com/np7205750-web/lawbox-app";
    static final String RELEASES = REPO + "/releases";
    private static final String API =
            "https://api.github.com/repos/np7205750-web/lawbox-app/releases/latest";
    private static final String UA = "LawBox-Android";

    /** 官方签名证书 SHA-256（scripts/debug.jks，1.2.0 起没换过）。改这个值等于换签名。 */
    static final String OFFICIAL_CERT_SHA256 =
            "b19d82bd8db3335537e853eb28ffea34d635702f966bc7d77c29ba0f34489411";

    private static BroadcastReceiver receiver;
    private static String downloadingName;

    /** 已校验通过、等用户授权后安装的包。 */
    private static Uri pendingUri;
    private static File pendingFile;

    private UpdateChecker() {
    }

    // ------------------------------------------------------------ 启动静默检查

    static void checkOnStart(final Activity act) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String tag = latestTag();                      // 302 跳转优先，省掉 API 配额
                    if (tag == null) return;
                    final String latest = tag.startsWith("v") ? tag.substring(1) : tag;
                    if (cmp(latest, versionName(act)) <= 0) return; // 已是最新，什么都不弹
                    final String apk = apkUrl(tag, latest);
                    if (!headOk(apk)) return;
                    new Handler(Looper.getMainLooper()).post(new Runnable() {
                        public void run() {
                            ask(act, latest, apk);
                        }
                    });
                } catch (Exception ignored) {
                    // 没网、被墙、接口变动：一律静默，不影响离线使用
                }
            }
        }, "update-check").start();
    }

    // ------------------------------------------------------------ 手动检查（关于页）

    /** 手动点「检测更新」：有没有新版都要给个结果，不能一声不吭。 */
    static void checkManual(final Activity act) {
        Toast.makeText(act, "正在检查更新…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                String tag = null;
                try {
                    tag = latestTag();
                } catch (Exception ignored) {
                }
                final String t = tag;
                final String cur = versionName(act);
                final Handler ui = new Handler(Looper.getMainLooper());
                if (t == null) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (act.isFinishing()) return;
                            failDialog(act, "没连上 GitHub，可能是网络问题（有些网络访问不了）。\n\n"
                                    + "不影响离线检索，也可以到发布页手动下载。");
                        }
                    });
                    return;
                }
                final String latest = t.startsWith("v") ? t.substring(1) : t;
                if (cmp(latest, cur) <= 0) {
                    ui.post(new Runnable() {
                        public void run() {
                            if (act.isFinishing()) return;
                            new AlertDialog.Builder(act)
                                    .setTitle("已是最新版本")
                                    .setMessage("当前 v" + cur + "，GitHub 上最新是 v" + latest
                                            + "。\n\n签名与之前版本一致，可直接覆盖升级。")
                                    .setPositiveButton("知道了", null)
                                    .show();
                        }
                    });
                    return;
                }
                final String url = apkUrl(t, latest);
                final boolean ok = headOk(url);
                ui.post(new Runnable() {
                    public void run() {
                        if (act.isFinishing()) return;
                        if (!ok) {
                            failDialog(act, "查到最新版本 v" + latest + "，但安装包地址打不开，"
                                    + "可能还在上传。稍后再试，或到发布页手动下载。");
                        } else {
                            ask(act, latest, url);
                        }
                    }
                });
            }
        }, "update-check-manual").start();
    }

    private static void failDialog(final Activity act, String msg) {
        new AlertDialog.Builder(act)
                .setTitle("检查更新失败")
                .setMessage(msg)
                .setPositiveButton("打开发布页", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        open(act, RELEASES);
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    static boolean headOk(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setRequestMethod("HEAD");
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", UA);
            return c.getResponseCode() == 200;
        } catch (Exception e) {
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static String apkUrl(String tag, String version) {
        return REPO + "/releases/download/" + tag + "/lawbox-" + version + ".apk";
    }

    /** releases/latest 会 302 到 /releases/tag/vX.Y.Z；拿不到再退回 API。 */
    static String latestTag() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    REPO + "/releases/latest").openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", UA);
            try {
                int code = c.getResponseCode();
                if (code >= 300 && code < 400) {
                    String loc = c.getHeaderField("Location");
                    if (loc != null) {
                        int i = loc.indexOf("/releases/tag/");
                        if (i > 0) {
                            String tag = loc.substring(i + 14).trim();
                            if (tag.endsWith("/")) tag = tag.substring(0, tag.length() - 1);
                            if (tag.length() > 0) return tag;
                        }
                    }
                }
            } finally {
                c.disconnect();
            }
            String json = get(API);
            return pick(json, "tag_name");
        } catch (Exception e) {
            return null;
        }
    }

    static void cleanup() {
        unregister(null);
    }

    static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    // ------------------------------------------------------------ 提示与下载

    private static void ask(final Activity act, final String latest, final String apk) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
                .setTitle("发现新版本 " + latest)
                .setMessage("当前版本 " + versionName(act) + "。\n\n更新会下载约 9 MB 的安装包，"
                        + "下载完先校验签名，通过后接着装；不更新也能继续离线用。")
                .setPositiveButton("立即更新", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        download(act, latest, apk);
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
    }

    private static void download(final Activity act, final String latest, final String apk) {
        try {
            DownloadManager dm = (DownloadManager) act.getSystemService(Context.DOWNLOAD_SERVICE);
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(apk));
            req.setTitle("法典检索 " + latest);
            req.setDescription("正在下载新版本…");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            downloadingName = "lawbox-" + latest + ".apk";
            req.setDestinationInExternalFilesDir(act, Environment.DIRECTORY_DOWNLOADS, downloadingName);
            final long id = dm.enqueue(req);
            register(act, dm, id);
            Toast.makeText(act, "已开始下载，完成会自动校验并安装", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(act, "下载失败：" + e.getMessage() + "\n可到 Releases 页面手动下载",
                    Toast.LENGTH_LONG).show();
        }
    }

    private static void register(final Activity act, final DownloadManager dm, final long id) {
        unregister(act);
        receiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (i == null || i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                unregister(act);
                Uri file = dm.getUriForDownloadedFile(id);
                if (file == null) {
                    Toast.makeText(act, "下载失败，请到 Releases 页面手动下载", Toast.LENGTH_LONG).show();
                    return;
                }
                File apk = localFile(act, dm, id);
                if (apk == null || !apk.isFile() || apk.length() == 0) {
                    Toast.makeText(act, "没找到下载好的安装包，请到文件管理器手动安装",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                Toast.makeText(act, "正在校验安装包签名…", Toast.LENGTH_SHORT).show();
                String fp = apkCertSha256(act, apk);
                if (!OFFICIAL_CERT_SHA256.equalsIgnoreCase(fp)) {
                    apk.delete();                       // 假冒包不留在手机上
                    badSignature(act, fp);
                    return;
                }
                install(act, file, apk);
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            act.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        } else {
            act.registerReceiver(receiver, f);
        }
    }

    /** DownloadManager 只给 content:// 供安装，文件路径得自己查一次列。 */
    private static File localFile(Activity act, DownloadManager dm, long id) {
        Cursor c = null;
        try {
            c = dm.query(new DownloadManager.Query().setFilterById(id));
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI);
                if (idx >= 0) {
                    String s = c.getString(idx);
                    if (s != null && s.startsWith("file:")) {
                        return new File(Uri.parse(s).getPath());
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (downloadingName != null) {
            File dir = act.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null) {
                File f = new File(dir, downloadingName);
                if (f.isFile()) return f;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ 签名校验

    /** 读 APK 里签名证书的 SHA-256；读不出来（不是 APK / 已损坏）返回 null。 */
    static String apkCertSha256(Context c, File apk) {
        try {
            String path = apk.getAbsolutePath();
            PackageManager pm = c.getPackageManager();
            byte[] cert;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo pi = pm.getPackageArchiveInfo(path,
                        PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi == null || pi.signingInfo == null) return null;
                SigningInfo si = pi.signingInfo;
                Signature[] sigs = si.hasMultipleSigners()
                        ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
                if (sigs == null || sigs.length == 0) return null;
                cert = sigs[0].toByteArray();
            } else {
                PackageInfo pi = pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES);
                if (pi == null || pi.signatures == null || pi.signatures.length == 0) return null;
                cert = pi.signatures[0].toByteArray();
            }
            byte[] d = MessageDigest.getInstance("SHA-256").digest(cert);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte x : d) {
                int v = x & 0xFF;
                if (v < 16) sb.append('0');
                sb.append(Integer.toHexString(v));
            }
            return sb.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    /** aabbcc… 显示成 AA:BB:CC…，方便和发布页上的指纹逐段核对。 */
    static String pretty(String hex) {
        if (hex == null) return "无法读取（不是有效的 APK）";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hex.length(); i += 2) {
            if (sb.length() > 0) sb.append(':');
            sb.append(hex.substring(i, Math.min(i + 2, hex.length())).toUpperCase());
        }
        return sb.toString();
    }

    private static void badSignature(final Activity act, final String actual) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
                .setTitle("安装包与官方签名不一致")
                .setMessage("这个安装包的签名证书不是官方的，说明它不是官方发布的版本"
                        + "（可能被篡改，或被换成了假冒包）。已经把它删掉，谨防上当受骗。\n\n"
                        + "官方签名指纹（SHA-256）：\n" + pretty(OFFICIAL_CERT_SHA256) + "\n\n"
                        + "这个包的指纹：\n" + pretty(actual) + "\n\n"
                        + "官方下载地址只有：" + RELEASES)
                .setPositiveButton("打开官方发布页", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        open(act, RELEASES);
                    }
                })
                .setNegativeButton("关闭", null)
                .show();
    }

    // ------------------------------------------------------------ 安装（含未知来源权限）

    private static boolean canInstall(Activity act) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try {
            return act.getPackageManager().canRequestPackageInstalls();
        } catch (Exception e) {
            return true;
        }
    }

    private static void install(final Activity act, final Uri uri, final File apk) {
        if (!canInstall(act)) {
            pendingUri = uri;
            pendingFile = apk;
            new AlertDialog.Builder(act)
                    .setTitle("需要允许安装未知应用")
                    .setMessage("Android 8 起系统默认不让应用自己装包。\n\n"
                            + "点「去开启」，在列表里给「法典检索」打开开关，返回后会自动接着装，"
                            + "不用再点一次。安装包已校验过，签名是官方的。")
                    .setPositiveButton("去开启", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            openInstallSettings(act);
                        }
                    })
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            pendingUri = null;
                            pendingFile = null;
                            Toast.makeText(act, "安装包已保留，可在文件管理器里手动安装",
                                    Toast.LENGTH_LONG).show();
                        }
                    })
                    .show();
            return;
        }
        doInstall(act, uri, apk);
    }

    /** 从系统设置页返回时调用：权限开好了就把压着的包接着装上。 */
    static void onResume(Activity act) {
        if (pendingUri == null || act == null || act.isFinishing()) return;
        if (!canInstall(act)) return;
        Uri uri = pendingUri;
        File apk = pendingFile;
        pendingUri = null;
        pendingFile = null;
        doInstall(act, uri, apk);
    }

    private static void doInstall(Activity act, Uri uri, File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                act.startActivity(i);
            } catch (Exception e2) {
                Toast.makeText(act, "无法调起安装器，请到文件管理器安装：\n" + apk.getAbsolutePath(),
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private static void openInstallSettings(final Activity act) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES);
                i.setData(Uri.parse("package:" + act.getPackageName()));
                act.startActivity(i);
                return;
            }
        } catch (Exception ignored) {
        }
        try {
            act.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(act, "找不到系统设置页，请手动到「设置 → 应用 → 法典检索 → 安装未知应用」开启",
                    Toast.LENGTH_LONG).show();
        }
    }

    private static void open(Activity act, String url) {
        try {
            act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(act, "没打开浏览器，地址是：" + url, Toast.LENGTH_LONG).show();
        }
    }

    private static void unregister(Activity act) {
        if (receiver == null) return;
        try {
            if (act != null) act.unregisterReceiver(receiver);
        } catch (Exception ignored) {
        }
        receiver = null;
    }

    // ------------------------------------------------------------ 取数与解析

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new Exception("HTTP " + code);
            InputStream in = c.getInputStream();
            try {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 1024 * 1024) break;
                    bos.write(buf, 0, n);
                }
                return new String(bos.toByteArray(), "UTF-8");
            } finally {
                in.close();
            }
        } finally {
            c.disconnect();
        }
    }

    /** 极简取字段：JSON 里第一个出现的 "key":"value"。 */
    static String pick(String json, String key) {
        String needle = "\"" + key + "\"";
        int i = json.indexOf(needle);
        if (i < 0) return null;
        int colon = json.indexOf(':', i + needle.length());
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int q2 = json.indexOf('"', q1 + 1);
        if (q2 < 0) return null;
        return json.substring(q1 + 1, q2);
    }

    /** 第一个以 .apk 结尾的附件地址。 */
    static String assetApk(String json) {
        int from = 0;
        while (true) {
            int i = json.indexOf("\"browser_download_url\"", from);
            if (i < 0) return null;
            String url = pick(json.substring(i), "browser_download_url");
            if (url == null) return null;
            if (url.endsWith(".apk")) return url;
            from = i + 22;
        }
    }

    /** 逐段比较版本号，1.2.10 > 1.2.9。 */
    static int cmp(String a, String b) {
        String[] x = a.split("\\.");
        String[] y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int xi = i < x.length ? num(x[i]) : 0;
            int yi = i < y.length ? num(y[i]) : 0;
            if (xi != yi) return xi > yi ? 1 : -1;
        }
        return 0;
    }

    private static int num(String s) {
        int v = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch < '0' || ch > '9') break;
            v = v * 10 + (ch - '0');
        }
        return v;
    }
}
