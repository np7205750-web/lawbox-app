package com.lawbox.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** 离线法典库：内置包 + 可选扩展包。全库流式扫描，不把上百 MB 文本读进内存。 */
public final class LawStore {

    /** 扩展包（部门规章）下载地址：随 Release 发布，永久稳定 */
    public static final String PACK_URL =
            "https://github.com/np7205750-web/lawbox-app/releases/latest/download/lawbox-dept.zip";

    private static final String CORE_INDEX = "laws.tsv";
    private static final String CORE_DATA = "clauses.tsv.gz";
    private static final String PACK_NAME = "pack-dept.zip";

    public interface Progress {
        void onScanned(int scanned, int found);
    }

    public interface ByteProgress {
        void onBytes(long done, long total);
    }

    public static final class Hit {
        public String law = "";
        public String chapter = "";
        public String no = "";
        public String text = "";
        public boolean fromPack = false;
    }

    private final Context ctx;
    private String coreMeta = "";
    private String packMeta = "";
    private String[] titles = new String[0];
    private String[] packTitles = null;
    /** 扩展包是否已装好（已校验过 zip 结构），缓存住免得每次检索都解一遍 */
    private Boolean packOk = null;
    /** 同一时刻只允许一个下载任务 */
    private static volatile boolean downloading = false;

    public LawStore(Context c) {
        ctx = c;
        // 上次下载被打断留下的半截文件，直接清掉，避免占空间也避免被当成本地包
        File part = new File(ctx.getFilesDir(), PACK_NAME + ".part");
        if (part.exists()) part.delete();
        try {
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(ctx.getAssets().open(CORE_INDEX), "UTF-8"));
            List<String> t = new ArrayList<String>();
            String line = br.readLine();
            if (line != null && line.startsWith("#")) coreMeta = line.substring(1).trim();
            while ((line = br.readLine()) != null) {
                int a = line.indexOf('\t');
                int b = line.indexOf('\t', a + 1);
                if (a < 0) continue;
                t.add(b > a ? line.substring(a + 1, b) : line.substring(a + 1));
            }
            br.close();
            titles = t.toArray(new String[t.size()]);
        } catch (IOException e) {
            titles = new String[0];
        }
    }

    public String coreMeta() {
        return coreMeta.isEmpty() ? (titles.length + " ?") : coreMeta;
    }

    public int coreLaws() {
        return titles.length;
    }

    public String packMeta() {
        if (!packReady()) return "";
        if (!packMeta.isEmpty()) return packMeta;
        try {
            ZipFile z = new ZipFile(packFile());
            try {
                ZipEntry e = z.getEntry(CORE_INDEX);
                if (e != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(z.getInputStream(e), "UTF-8"));
                    String line = br.readLine();
                    if (line != null && line.startsWith("#")) packMeta = line.substring(1).trim();
                    br.close();
                }
            } finally {
                z.close();
            }
        } catch (IOException e) {
            packMeta = "";
        }
        return packMeta;
    }

    public File packFile() {
        return new File(ctx.getFilesDir(), PACK_NAME);
    }

    /** 扩展包已装且结构完整才算「存在」；只看文件大小会被半截包骗过去。 */
    public boolean packReady() {
        if (packOk == null) packOk = verifyPack(packFile());
        return packOk;
    }

    public static boolean isDownloading() {
        return downloading;
    }

    /** 扩展包里有多少部法规（已装才有意义）。 */
    public int packLaws() {
        if (!packReady()) return 0;
        return packTitles().length;
    }

    public long packBytes() {
        File f = packFile();
        return f.isFile() ? f.length() : 0;
    }

    public void deletePack() {
        File f = packFile();
        if (f.exists()) f.delete();
        File part = new File(ctx.getFilesDir(), PACK_NAME + ".part");
        if (part.exists()) part.delete();
        packMeta = "";
        packTitles = null;
        packOk = false;
    }

    /** 真正的校验：文件够大 + zip 能打开 + 两个必需条目都在。 */
    private static boolean verifyPack(File f) {
        if (!f.isFile() || f.length() < 1024 * 1024) return false;
        ZipFile z = null;
        try {
            z = new ZipFile(f);
            ZipEntry idx = z.getEntry(CORE_INDEX);
            ZipEntry dat = z.getEntry(CORE_DATA);
            if (idx == null || dat == null) return false;
            if (idx.getSize() == 0 || dat.getSize() == 0) return false;
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            closeQuietly(null, z);
        }
    }

    private String[] packTitles() {
        if (packTitles != null) return packTitles;
        List<String> t = new ArrayList<String>();
        try {
            ZipFile z = new ZipFile(packFile());
            try {
                ZipEntry e = z.getEntry(CORE_INDEX);
                if (e != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(z.getInputStream(e), "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.startsWith("#")) continue;
                        int a = line.indexOf('\t');
                        int b = line.indexOf('\t', a + 1);
                        if (a < 0) continue;
                        t.add(b > a ? line.substring(a + 1, b) : line.substring(a + 1));
                    }
                    br.close();
                }
            } finally {
                z.close();
            }
        } catch (IOException e) {
            // 扩展包损坏时按空表处理，不影响内置检索
        }
        packTitles = t.toArray(new String[t.size()]);
        return packTitles;
    }

    /** 关键词按空格切分，必须全部命中（AND）。 */
    public static String[] keywords(String q) {
        if (q == null) return new String[0];
        String s = q.trim();
        if (s.isEmpty()) return new String[0];
        String[] raw = s.split("\\s+");
        List<String> out = new ArrayList<String>();
        for (String k : raw) {
            if (k.length() > 0 && !out.contains(k)) out.add(k);
        }
        return out.toArray(new String[out.size()]);
    }

    public List<Hit> search(String q, int limit, Progress p) {
        List<Hit> out = new ArrayList<Hit>();
        String[] kws = keywords(q);
        if (kws.length == 0) return out;
        InputStream in = null;
        try {
            in = ctx.getAssets().open(CORE_DATA);
            BufferedReader br = new BufferedReader(
                    new InputStreamReader(new GZIPInputStream(in), "UTF-8"), 1 << 16);
            scan(br, titles, kws, out, limit, p, false);
            br.close();
        } catch (IOException e) {
            // 内置库坏了也不崩，返回已找到的
        } finally {
            closeQuietly(in);
        }
        if (packReady()) {
            ZipFile z = null;
            try {
                z = new ZipFile(packFile());
                ZipEntry e = z.getEntry(CORE_DATA);
                if (e != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(new GZIPInputStream(z.getInputStream(e)), "UTF-8"),
                            1 << 16);
                    scan(br, packTitles(), kws, out, limit, p, true);
                    br.close();
                }
            } catch (IOException e) {
                // 扩展包读取失败不影响内置结果
            } finally {
                closeQuietly(null, z);
            }
        }
        return out;
    }

    private void scan(BufferedReader br, String[] t, String[] kws, List<Hit> out, int limit,
                      Progress p, boolean fromPack) throws IOException {
        String line;
        int scanned = 0;
        while ((line = br.readLine()) != null) {
            scanned++;
            if (p != null && scanned % 20000 == 0) p.onScanned(scanned, out.size());
            int a = line.indexOf('\t');
            if (a < 0) continue;
            int b = line.indexOf('\t', a + 1);
            if (b < 0) continue;
            int c = line.indexOf('\t', b + 1);
            if (c < 0) continue;
            String body = line.substring(c + 1);
            if (!containsAll(body, kws)) {
                int id0 = Ints.of(line.substring(0, a), -1);
                String law0 = (id0 >= 0 && id0 < t.length) ? t[id0] : "";
                String head = law0 + " " + line.substring(b + 1, c);
                if (!containsAll(head, kws)) continue;
            }
            Hit h = new Hit();
            int id = Ints.of(line.substring(0, a), -1);
            h.law = (id >= 0 && id < t.length) ? t[id] : "未知法规";
            h.chapter = line.substring(a + 1, b);
            h.no = line.substring(b + 1, c);
            h.text = body;
            h.fromPack = fromPack;
            out.add(h);
            if (out.size() >= limit) return;
        }
        if (p != null) p.onScanned(scanned, out.size());
    }

    private static boolean containsAll(String s, String[] kws) {
        for (String k : kws) {
            if (s.indexOf(k) < 0) return false;
        }
        return true;
    }

    /** 把内置库导出成文件，用户可拷走/备份 —— 离线包看得见摸得着。 */
    public File exportCore() throws IOException {
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        File out = new File(dir, "lawbox-core.tsv.gz");
        InputStream in = ctx.getAssets().open(CORE_DATA);
        try {
            OutputStream os = new FileOutputStream(out);
            try {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                os.flush();
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        return out;
    }

    public void downloadPack(String url, ByteProgress p) throws IOException {
        // 已经装过就别再下：一条规矩，装完就只能删或留着用
        if (packReady()) throw new IOException("扩展包已安装，不用重复下载");
        if (downloading) throw new IOException("扩展包正在下载中，请稍等");
        downloading = true;
        File tmp = new File(ctx.getFilesDir(), PACK_NAME + ".part");
        if (tmp.exists()) tmp.delete();
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", "LawBox/1.0");
            int code = c.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            long total = c.getContentLength();
            InputStream in = c.getInputStream();
            OutputStream os = new FileOutputStream(tmp);
            try {
                byte[] buf = new byte[1 << 16];
                long done = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                    done += n;
                    if (p != null) p.onBytes(done, total);
                }
                os.flush();
            } finally {
                os.close();
                in.close();
            }
        } catch (IOException e) {
            downloading = false;
            tmp.delete();
            throw e;
        } finally {
            if (c != null) c.disconnect();
        }
        try {
            if (tmp.length() < 1024 * 1024) {
                tmp.delete();
                throw new IOException("下载内容不完整");
            }
            // 下完先验一遍结构，坏包不许落地，避免"看着装好了其实搜不到"
            if (!verifyPack(tmp)) {
                tmp.delete();
                throw new IOException("下载的扩展包校验失败，请重试");
            }
            File dst = packFile();
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("无法写入扩展包");
            packMeta = "";
            packTitles = null;
            packOk = true;
        } finally {
            downloading = false;
        }
    }

    private static void closeQuietly(InputStream in) {
        if (in != null) {
            try {
                in.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void closeQuietly(InputStream in, ZipFile z) {
        if (z == null) return;
        try {
            z.close();
        } catch (IOException ignored) {
        }
    }

    /** 不依赖 Integer.parseInt 的异常开销。 */
    static final class Ints {
        private Ints() {
        }

        static int of(String s, int def) {
            if (s == null || s.isEmpty() || s.length() > 9) return def;
            int v = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch < '0' || ch > '9') return def;
                v = v * 10 + (ch - '0');
            }
            return v;
        }
    }
}
