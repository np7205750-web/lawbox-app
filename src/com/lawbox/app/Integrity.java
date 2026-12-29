package com.lawbox.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import java.io.File;
import java.security.MessageDigest;

/**
 * 签名自校验。
 *
 * 防的是「拿官方包用 MT 管理器之类重签名后当官方发」这一类事：
 * 官方证书指纹不以明文出现在 dex 里（拆成三段异或存放，运行时拼回来），
 * 然后分别和「当前安装的这份 App」以及「下载回来的更新包」比对。
 *
 * 边界：本地校验只能抬高门槛，挡不住有人改代码把整段判断删掉再签名。
 * 真防篡改要靠应用商店签名校验或服务端凭证；本项目纯离线运行，只能做到这一步。
 */
final class Integrity {

    // ---------------------------------------------------------------- 官方指纹

    /** 官方证书 SHA-256 拆三段异或存放：dex 里搜不到明文，没法直接字符串替换。 */
    private static final int K1 = 0x5A;
    private static final int K2 = 0x37;
    private static final int K3 = 0x6D;

    private static final int[] P1 = {
            56, 107, 99, 62, 98, 104, 56, 62, 98, 62, 56, 105, 105, 105, 111, 111, 105, 109, 63, 98, 111, 105
    };
    private static final int[] P2 = {
            82, 85, 5, 15, 81, 81, 82, 86, 4, 3, 83, 1, 4, 2, 0, 7, 5, 81, 14, 1, 1, 85
    };
    private static final int[] P3 = {
            14, 90, 9, 90, 90, 14, 95, 84, 15, 12, 93, 11, 94, 89, 89, 85, 84, 89, 92, 92
    };

    private Integrity() {
    }

    /** 官方证书指纹（小写 hex，64 字符）。 */
    static String expected() {
        StringBuilder sb = new StringBuilder(64);
        append(sb, P1, K1);
        append(sb, P2, K2);
        append(sb, P3, K3);
        return sb.toString();
    }

    private static void append(StringBuilder sb, int[] part, int key) {
        for (int v : part) {
            sb.append((char) (v ^ key));
        }
    }

    // ---------------------------------------------------------------- 自己

    /** 当前安装的这份 App 是不是官方签名。false 说明被重签过。 */
    static boolean selfOk(Context c) {
        return expected().equalsIgnoreCase(signerSha256(c));
    }

    /** 读当前已安装包的签名证书 SHA-256；读不出来返回 null。 */
    static String signerSha256(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo pi;
            byte[] cert;
            if (Build.VERSION.SDK_INT >= 28) {
                pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (pi == null || pi.signingInfo == null) return null;
                SigningInfo si = pi.signingInfo;
                // 官方包只有一个签名者；多签名或签名历史被换，都算异常
                if (si.hasMultipleSigners()) return null;
                Signature[] history = si.getSigningCertificateHistory();
                if (history == null || history.length != 1) return null;
                cert = history[0].toByteArray();
            } else {
                pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
                if (pi == null || pi.signatures == null || pi.signatures.length != 1) return null;
                cert = pi.signatures[0].toByteArray();
            }
            return sha256(cert);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * 启动自检：签名对就什么都不做；不对就弹一个关不掉的窗，只能退出或去官方发布页。
     * 返回 true 表示可以继续用。
     */
    static boolean guard(final Activity act) {
        String actual = signerSha256(act);
        if (expected().equalsIgnoreCase(actual)) return true;

        new AlertDialog.Builder(act)
                .setTitle("当前程序签名与官方不一致")
                .setMessage("这份「法典检索」不是官方签名的安装包，说明它被重新签名或修改过，"
                        + "谨防上当受骗。\n\n"
                        + "官方签名指纹（SHA-256）：\n" + wrap(expected()) + "\n\n"
                        + "当前程序指纹：\n" + wrap(actual) + "\n\n"
                        + "官方版本只从这里发布：" + UpdateChecker.RELEASES + "\n"
                        + "（若你是在自己电脑上用 MT 管理器重签测试，请换回官方包再跑。）")
                .setCancelable(false)
                .setPositiveButton("退出", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        act.finishAffinity();
                        System.exit(0);
                    }
                })
                .setNegativeButton("打开官方发布页", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            act.startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse(UpdateChecker.RELEASES)));
                        } catch (Exception e) {
                            Toast.makeText(act, UpdateChecker.RELEASES, Toast.LENGTH_LONG).show();
                        }
                        act.finishAffinity();
                    }
                })
                .show();
        return false;
    }

    // ---------------------------------------------------------------- 下载回来的更新包

    /** 读 APK 文件里签名证书的 SHA-256；读不出来（不是 APK / 已损坏）返回 null。 */
    static String apkSha256(Context c, File apk) {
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
                if (sigs == null || sigs.length != 1) return null;
                cert = sigs[0].toByteArray();
            } else {
                PackageInfo pi = pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES);
                if (pi == null || pi.signatures == null || pi.signatures.length != 1) return null;
                cert = pi.signatures[0].toByteArray();
            }
            return sha256(cert);
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean apkOk(Context c, File apk) {
        return apk != null && expected().equalsIgnoreCase(apkSha256(c, apk));
    }

    // ---------------------------------------------------------------- 显示

    private static String sha256(byte[] data) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte x : d) {
            int v = x & 0xFF;
            if (v < 16) sb.append('0');
            sb.append(Integer.toHexString(v));
        }
        return sb.toString();
    }

    /** aabbcc… → AA:BB:CC… */
    static String pretty(String hex) {
        if (hex == null) return "无法读取（不是有效的 APK）";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hex.length(); i += 2) {
            if (sb.length() > 0) sb.append(':');
            sb.append(hex.substring(i, Math.min(i + 2, hex.length())).toUpperCase());
        }
        return sb.toString();
    }

    /** 每 8 组折一行，手机上不至于溢出屏幕。 */
    static String wrap(String hex) {
        String p = pretty(hex);
        String[] parts = p.split(":");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(i % 8 == 0 ? "\n" : ":");
            sb.append(parts[i]);
        }
        return sb.toString();
    }
}
