package com.lawbox.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * 启动时查一次 GitHub Release：有新版本弹窗询问，没有新版本一个字都不弹。
 * 更新走系统 DownloadManager（断点续传、通知栏进度），下载完成后交给系统安装器。
 */
final class UpdateChecker {

    private static final String API =
            "https://api.github.com/repos/np7205750-web/lawbox-app/releases/latest";
    private static final String UA = "LawBox-Android";

    private static BroadcastReceiver receiver;

    private UpdateChecker() {
    }

    static void checkOnStart(final Activity act) {
        new Thread(new Runnable() {
            public void run() {
                try {
                    String tag = latestTag();                      // 302 跳转优先，省掉 API 配额
                    if (tag == null) return;
                    final String latest = tag.startsWith("v") ? tag.substring(1) : tag;
                    if (cmp(latest, versionName(act)) <= 0) return; // 已是最新，什么都不弹
                    final String apk = "https://github.com/np7205750-web/lawbox-app/releases/download/"
                            + tag + "/lawbox-" + latest + ".apk";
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

    /** releases/latest 会 302 到 /releases/tag/vX.Y.Z；拿不到再退回 API。 */
    static String latestTag() {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://github.com/np7205750-web/lawbox-app/releases/latest").openConnection();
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

    private static String versionName(Activity act) {
        try {
            return act.getPackageManager().getPackageInfo(act.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "0";
        }
    }

    private static void ask(final Activity act, final String latest, final String apk) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
                .setTitle("发现新版本 " + latest)
                .setMessage("当前版本 " + versionName(act) + "。\n\n更新会下载约 9 MB 的安装包，"
                        + "下载完成后点通知栏里的包继续安装；不更新也能继续离线用。")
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
            req.setDestinationInExternalFilesDir(act, Environment.DIRECTORY_DOWNLOADS,
                    "lawbox-" + latest + ".apk");
            final long id = dm.enqueue(req);
            register(act, dm, id);
            Toast.makeText(act, "已开始下载，完成后点通知安装", Toast.LENGTH_LONG).show();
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
                try {
                    Intent install = new Intent(Intent.ACTION_VIEW);
                    install.setDataAndType(file, "application/vnd.android.package-archive");
                    install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    act.startActivity(install);
                } catch (Exception e) {
                    Toast.makeText(act, "无法调起安装器，请到文件管理器安装已下载的 APK",
                            Toast.LENGTH_LONG).show();
                }
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            act.registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        } else {
            act.registerReceiver(receiver, f);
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
