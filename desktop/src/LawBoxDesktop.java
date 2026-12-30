import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 法典检索 · 桌面版
 *
 * 与安卓版共用同一套离线语料（data/clauses.tsv.gz + data/laws.tsv）：
 * 首行 "# 法规数 条文数"，正文每行 "法规id<TAB>章<TAB>条号<TAB>正文"。
 * 全库 GZIP 流式扫描，不把上百 MB 文本读进内存；零第三方依赖，只要求本机有 Java 8+。
 */
public final class LawBoxDesktop {

    static final String TITLE = "法典检索 · 桌面版";
    static final String PACK_URL =
            "https://github.com/np7205750-web/lawbox-app/releases/latest/download/lawbox-dept.zip";
    static final String ONLINE_URL = "https://flk.npc.gov.cn/";
    static final String APP_VERSION = "1.5.1";
    static final String REPO_URL = "https://github.com/np7205750-web/lawbox-app";
    static final String RELEASES_URL = REPO_URL + "/releases";
    /** 安卓版安装包的官方签名证书指纹，桌面版「关于」里一并展示，便于逐个核对下载来源。 */
    static final String CERT_SHA256 =
            "B1:9D:82:BD:8D:B3:33:55:37:E8:53:EB:28:FF:EA:34:D6:35:70:2F:96:6B:C7:D7:7C:29:BA:0F:34:48:94:11";
    static final String API =
            "https://api.github.com/repos/np7205750-web/lawbox-app/releases/latest";

    /** 当前系统对应的附件后缀：Windows/macOS 是 zip，Linux 是 tar.gz。 */
    static String osTag() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) return "windows";
        if (os.contains("mac") || os.contains("darwin")) return "macos";
        return "linux";
    }

    static String assetFileName(String version) {
        String t = osTag();
        return "lawbox-desktop-" + version + ("linux".equals(t) ? "-linux.tar.gz" : "-" + t + ".zip");
    }

    static final Color PAPER = new Color(0xF7F3E8);
    static final Color INK = new Color(0x2B2B2B);
    static final Color GOLD = new Color(0x8C6B24);
    static final Color CARD = new Color(0xFFFDF6);
    static boolean DEMO = false;

    public static void main(String[] args) {
        if (args.length > 0 && "--checkupdate".equals(args[0])) {
            System.exit(cliCheckUpdate());
        }
        for (String a : args) if ("--demo".equals(a)) DEMO = true;
        if (args.length > 0 && "--selftest".equals(args[0])) {
            System.exit(runSelfTest(args.length > 1 ? args[1] : "善意取得"));
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        SwingUtilities.invokeLater(new Runnable() {
            public void run() {
                new Frame().setVisible(true);
            }
        });
    }

    // ---------------------------------------------------------------- 数据层

    /** 一条检索结果。 */
    static final class Hit {
        String law = "";
        String chapter = "";
        String no = "";
        String text = "";
        boolean fromPack;

        String headline() {
            StringBuilder sb = new StringBuilder(law);
            if (chapter != null && chapter.length() > 0) sb.append(" · ").append(chapter);
            sb.append(" · ").append(no);
            return sb.toString();
        }

        String snippet(int max) {
            String t = text.replace('\n', ' ').trim();
            return t.length() <= max ? t : t.substring(0, max) + "…";
        }
    }

    /** 内置库 + 可选扩展包。 */
    static final class Store {
        final File home;
        final File coreData;
        final File coreIndex;
        final File packFile;
        String[] titles = new String[0];
        String meta = "";
        String packMeta = "";
        String[] packTitles;

        Store(File home) {
            this.home = home;
            this.coreData = new File(home, "data/clauses.tsv.gz");
            this.coreIndex = new File(home, "data/laws.tsv");
            this.packFile = new File(home, "data/pack-dept.zip");
        }

        boolean coreReady() {
            return coreData.isFile() && coreIndex.isFile();
        }

        boolean packReady() {
            return verifyPack(packFile);
        }

        /** 文件够大 + zip 能打开 + 两个必需条目都在，才算真的装好了。 */
        static boolean verifyPack(File f) {
            if (f == null || !f.isFile() || f.length() < 1024 * 1024) return false;
            ZipFile z = null;
            try {
                z = new ZipFile(f);
                ZipEntry idx = z.getEntry("laws.tsv");
                ZipEntry dat = z.getEntry("clauses.tsv.gz");
                return idx != null && dat != null && idx.getSize() != 0 && dat.getSize() != 0;
            } catch (IOException e) {
                return false;
            } finally {
                if (z != null) {
                    try {
                        z.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        }

        void loadIndex() {
            List<String> t = new ArrayList<String>();
            BufferedReader br = null;
            try {
                br = new BufferedReader(new InputStreamReader(
                        new FileInputStream(coreIndex), "UTF-8"));
                String line = br.readLine();
                if (line != null && line.startsWith("#")) meta = line.substring(1).trim();
                while ((line = br.readLine()) != null) {
                    int a = line.indexOf('\t');
                    if (a < 0) continue;
                    int b = line.indexOf('\t', a + 1);
                    t.add(b > a ? line.substring(a + 1, b) : line.substring(a + 1));
                }
            } catch (IOException e) {
                meta = "";
            } finally {
                closeQuietly(br);
            }
            titles = t.toArray(new String[t.size()]);
        }

        String packMeta() {
            if (!packReady()) return "";
            if (packMeta.length() > 0) return packMeta;
            ZipFile z = null;
            try {
                z = new ZipFile(packFile);
                ZipEntry e = z.getEntry("laws.tsv");
                if (e != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(z.getInputStream(e), "UTF-8"));
                    String line = br.readLine();
                    if (line != null && line.startsWith("#")) packMeta = line.substring(1).trim();
                    br.close();
                }
            } catch (IOException e) {
                packMeta = "";
            } finally {
                closeQuietly(z);
            }
            return packMeta;
        }

        String[] packTitles() {
            if (packTitles != null) return packTitles;
            List<String> t = new ArrayList<String>();
            ZipFile z = null;
            try {
                z = new ZipFile(packFile);
                ZipEntry e = z.getEntry("laws.tsv");
                if (e != null) {
                    BufferedReader br = new BufferedReader(
                            new InputStreamReader(z.getInputStream(e), "UTF-8"));
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (line.startsWith("#")) continue;
                        int a = line.indexOf('\t');
                        if (a < 0) continue;
                        int b = line.indexOf('\t', a + 1);
                        t.add(b > a ? line.substring(a + 1, b) : line.substring(a + 1));
                    }
                    br.close();
                }
            } catch (IOException e) {
                // 扩展包损坏按空表处理，内置检索照常
            } finally {
                closeQuietly(z);
            }
            packTitles = t.toArray(new String[t.size()]);
            return packTitles;
        }

        interface Progress {
            void onProgress(int scanned, int found);
        }

        List<Hit> search(String query, int limit, Progress p) throws IOException {
            String[] kws = keywords(query);
            List<Hit> out = new ArrayList<Hit>();
            if (kws.length == 0) return out;
            BufferedReader br = open(new FileInputStream(coreData), 1 << 16);
            try {
                scan(br, titles, kws, out, limit, p, false);
            } finally {
                closeQuietly(br);
            }
            if (packReady() && out.size() < limit) {
                ZipFile z = null;
                try {
                    z = new ZipFile(packFile);
                    ZipEntry e = z.getEntry("clauses.tsv.gz");
                    if (e != null) {
                        BufferedReader pb = new BufferedReader(
                                new InputStreamReader(new GZIPInputStream(z.getInputStream(e)), "UTF-8"),
                                1 << 16);
                        try {
                            scan(pb, packTitles(), kws, out, limit, p, true);
                        } finally {
                            closeQuietly(pb);
                        }
                    }
                } catch (IOException e) {
                    // 扩展包读不了不影响内置结果
                } finally {
                    closeQuietly(z);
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
                if (p != null && scanned % 20000 == 0) p.onProgress(scanned, out.size());
                int a = line.indexOf('\t');
                if (a < 0) continue;
                int b = line.indexOf('\t', a + 1);
                if (b < 0) continue;
                int c = line.indexOf('\t', b + 1);
                if (c < 0) continue;
                String body = line.substring(c + 1);
                if (!containsAll(body, kws)) {
                    int id = Ints.of(line.substring(0, a), -1);
                    String law = (id >= 0 && id < t.length) ? t[id] : "";
                    if (!containsAll(law + " " + line.substring(b + 1, c), kws)) continue;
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
            if (p != null) p.onProgress(scanned, out.size());
        }

        File exportCore() throws IOException {
            File dir = new File(home, "离线包");
            if (!dir.isDirectory() && !dir.mkdirs()) dir = home;
            File dst = new File(dir, "lawbox-core.tsv.gz");
            copy(coreData, dst);
            return dst;
        }

        File importPack(File zf) throws IOException {
            if (!zf.isFile() || zf.length() < 1024 * 1024) throw new IOException("文件不完整");
            if (!verifyPack(zf)) throw new IOException("不是有效的扩展包（缺 laws.tsv / clauses.tsv.gz）");
            File dir = packFile.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            copy(zf, packFile);
            packMeta = "";
            packTitles = null;
            return packFile;
        }

        void deletePack() {
            if (packFile.exists()) packFile.delete();
            packMeta = "";
            packTitles = null;
        }
    }

    static String[] keywords(String q) {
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

    static boolean containsAll(String s, String[] kws) {
        for (String k : kws) {
            if (s.indexOf(k) < 0) return false;
        }
        return true;
    }

    // ---------------------------------------------------------------- 界面

    static final class Frame extends JFrame {
        final Store store;
        final JTextField input = new JTextField();
        final DefaultListModel<Hit> model = new DefaultListModel<Hit>();
        final JList<Hit> list = new JList<Hit>(model);
        final JTextArea detail = new JTextArea();
        final JLabel status = new JLabel(" ");
        final JLabel detailTitle = new JLabel(" ");
        final JButton deletePack = new JButton("删除扩展包");
        final JButton downloadPack = new JButton("下载扩展包 12MB");

        Frame() {
            super(TITLE);
            store = new Store(homeDir());
            setDefaultCloseOperation(EXIT_ON_CLOSE);
            setMinimumSize(new Dimension(880, 620));
            setSize(1040, 760);
            setLocationRelativeTo(null);
            getContentPane().setBackground(PAPER);

            JPanel north = new JPanel();
            north.setBackground(PAPER);
            north.setLayout(new BoxLayout(north, BoxLayout.Y_AXIS));
            north.setBorder(new EmptyBorder(14, 16, 8, 16));

            JLabel brand = new JLabel("法典检索");
            brand.setFont(font(Font.BOLD, 22));
            brand.setForeground(GOLD);
            JLabel sub = new JLabel("离线全文检索 · 中国法律法规");
            sub.setFont(font(Font.PLAIN, 12));
            sub.setForeground(new Color(0x7A7062));
            JPanel brandRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
            brandRow.setOpaque(false);
            brandRow.add(brand);
            brandRow.add(sub);

            JPanel searchRow = new JPanel(new BorderLayout(8, 0));
            searchRow.setOpaque(false);
            input.setFont(font(Font.PLAIN, 16));
            input.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(0xD9CFB4)),
                    new EmptyBorder(8, 10, 8, 10)));
            JButton go = new JButton("检索");
            JButton clear = new JButton("清空");
            style(go, true);
            style(clear, false);
            JPanel goBox = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            goBox.setOpaque(false);
            goBox.add(go);
            goBox.add(clear);
            searchRow.add(input, BorderLayout.CENTER);
            searchRow.add(goBox, BorderLayout.EAST);

            JPanel toolRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
            toolRow.setOpaque(false);
            JButton online = new JButton("在线数据库");
            JButton export = new JButton("导出离线包");
            JButton importPack = new JButton("导入扩展包");
            style(online, false);
            style(export, false);
            style(downloadPack, false);
            style(importPack, false);
            style(deletePack, false);
            deletePack.setVisible(false);
            toolRow.add(online);
            toolRow.add(export);
            toolRow.add(downloadPack);
            toolRow.add(importPack);
            toolRow.add(deletePack);

            north.add(brandRow);
            north.add(Box.createVerticalStrut(10));
            north.add(searchRow);
            north.add(Box.createVerticalStrut(8));
            north.add(toolRow);

            list.setBackground(CARD);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.setFixedCellHeight(-1);
            list.setCellRenderer(new Renderer());
            list.setBorder(new EmptyBorder(4, 4, 4, 4));

            detail.setEditable(false);
            detail.setLineWrap(true);
            detail.setWrapStyleWord(true);
            detail.setFont(font(Font.PLAIN, 15));
            detail.setBackground(CARD);
            detail.setForeground(INK);
            detail.setBorder(new EmptyBorder(14, 16, 14, 16));

            detailTitle.setFont(font(Font.BOLD, 15));
            detailTitle.setForeground(GOLD);
            detailTitle.setBorder(new EmptyBorder(6, 8, 0, 8));

            JButton copy = new JButton("复制全文");
            style(copy, false);
            JPanel detailSouth = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 6));
            detailSouth.setBackground(PAPER);
            detailSouth.add(copy);

            JPanel detailPanel = new JPanel(new BorderLayout());
            detailPanel.setBackground(CARD);
            detailPanel.add(detailTitle, BorderLayout.NORTH);
            JScrollPane detailScroll = new JScrollPane(detail);
            detailScroll.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(0xE2D8BE)));
            detailPanel.add(detailScroll, BorderLayout.CENTER);
            detailPanel.add(detailSouth, BorderLayout.SOUTH);

            JScrollPane listScroll = new JScrollPane(list);
            listScroll.setBorder(BorderFactory.createLineBorder(new Color(0xE2D8BE)));

            JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listScroll, detailPanel);
            split.setResizeWeight(0.42);
            split.setBorder(new EmptyBorder(0, 16, 0, 16));
            split.setDividerSize(6);

            status.setFont(font(Font.PLAIN, 12));
            status.setForeground(new Color(0x7A7062));
            status.setBorder(new EmptyBorder(4, 18, 2, 18));

            final JLabel credit = new JLabel("关于 · v" + currentVersion()
                    + "  ·  Apache License 2.0  ·  © 2026 np7205750-web  ·  github.com/np7205750-web/lawbox-app");
            credit.setFont(font(Font.PLAIN, 11));
            credit.setForeground(new Color(0x9A9082));
            credit.setBorder(new EmptyBorder(0, 18, 8, 18));
            credit.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            credit.addMouseListener(new MouseAdapter() {
                public void mouseClicked(MouseEvent e) {
                    showAbout();
                }
            });

            JPanel south = new JPanel();
            south.setOpaque(false);
            south.setLayout(new BoxLayout(south, BoxLayout.Y_AXIS));
            south.add(status);
            south.add(credit);

            JPanel center = new JPanel(new BorderLayout());
            center.setBackground(PAPER);
            center.add(split, BorderLayout.CENTER);
            center.add(south, BorderLayout.SOUTH);

            add(north, BorderLayout.NORTH);
            add(center, BorderLayout.CENTER);

            ActionListener doSearch = new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    startSearch();
                }
            };
            go.addActionListener(doSearch);
            input.addActionListener(doSearch);
            clear.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    input.setText("");
                    input.requestFocusInWindow();
                }
            });
            list.addListSelectionListener(new javax.swing.event.ListSelectionListener() {
                public void valueChanged(javax.swing.event.ListSelectionEvent e) {
                    if (!e.getValueIsAdjusting()) showDetail();
                }
            });
            copy.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    copyDetail();
                }
            });
            online.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    openOnline();
                }
            });
            export.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    doExport();
                }
            });
            downloadPack.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    doDownload();
                }
            });
            importPack.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    doImport();
                }
            });
            deletePack.addActionListener(new ActionListener() {
                public void actionPerformed(ActionEvent e) {
                    doDeletePack();
                }
            });

            boot();
            if (!DEMO) checkUpdate();
        }

        void boot() {
            if (!store.coreReady()) {
                status.setText("未找到离线库：请把 data 文件夹放在程序同目录（clauses.tsv.gz + laws.tsv）");
                detailTitle.setText("离线库缺失");
                detail.setText("程序需要同目录下的 data/clauses.tsv.gz 与 data/laws.tsv。\n"
                        + "这两个文件在发布页的桌面版压缩包里已经带好，解压后直接运行即可。");
                return;
            }
            store.loadIndex();
            StringBuilder sb = new StringBuilder(store.meta.length() > 0 ? store.meta : store.titles.length + " 部");
            if (store.packReady()) sb.append("　＋部门规章 ").append(store.packMeta());
            status.setText("离线库：" + sb + "　·　输入关键词按回车，多个关键词用空格分开（同时包含）");
            syncPackButtons();
            detailTitle.setText("就绪");
            detail.setText("输入关键词后回车，例如：善意取得、显失公平、正当防卫。\n"
                    + "多个关键词用空格分隔，条文必须同时包含它们。");
            input.requestFocusInWindow();
            if (DEMO) {
                input.setText("善意取得");
                SwingUtilities.invokeLater(new Runnable() {
                    public void run() {
                        startSearch();
                    }
                });
            }
        }

        void startSearch() {
            final String q = input.getText().trim();
            if (q.isEmpty()) {
                status.setText("请输入关键词");
                return;
            }
            if (!store.coreReady()) {
                status.setText("离线库缺失，无法检索");
                return;
            }
            status.setText("检索中…");
            model.clear();
            detailTitle.setText(" ");
            detail.setText("");
            list.revalidate();
            new SwingWorker<List<Hit>, Void>() {
                protected List<Hit> doInBackground() {
                    try {
                        return store.search(q, 500, new Store.Progress() {
                            public void onProgress(final int scanned, final int found) {
                                SwingUtilities.invokeLater(new Runnable() {
                                    public void run() {
                                        status.setText("检索中… 已扫描 " + scanned + " 条，命中 " + found);
                                    }
                                });
                            }
                        });
                    } catch (IOException e) {
                        return null;
                    }
                }

                protected void done() {
                    List<Hit> hits;
                    try {
                        hits = get();
                    } catch (Exception e) {
                        hits = null;
                    }
                    if (hits == null) {
                        status.setText("检索失败：离线库读取异常");
                        return;
                    }
                    for (Hit h : hits) model.addElement(h);
                    status.setText("命中 " + hits.size() + " 条" + (hits.size() >= 500 ? "（已到 500 条上限，请加关键词缩小范围）" : "")
                            + "　·　关键词：" + q);
                    if (!hits.isEmpty()) {
                        list.setSelectedIndex(0);
                        showDetail();
                    } else {
                        detailTitle.setText("没有命中");
                        detail.setText("换个说法试试，比如只搜核心词「善意取得」「表见代理」「不可抗力」。\n"
                                + "扩展包里是部门规章，装了之后也能被检索到。");
                    }
                }
            }.execute();
        }

        void showDetail() {
            Hit h = list.getSelectedValue();
            if (h == null) return;
            detailTitle.setText(h.headline() + (h.fromPack ? "　[扩展包]" : ""));
            detail.setText(h.text);
            detail.setCaretPosition(0);
        }

        void copyDetail() {
            if (detail.getText().isEmpty()) return;
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new java.awt.datatransfer.StringSelection(detailTitle.getText() + "\n" + detail.getText()),
                    null);
            status.setText("已复制全文（含法规名与条号）到剪贴板");
        }

        void openOnline() {
            try {
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    throw new IOException("系统不支持打开浏览器");
                }
                Desktop.getDesktop().browse(new URL(ONLINE_URL).toURI());
                status.setText("已在浏览器打开国家法律法规数据库，可在官方站核对最新文本");
            } catch (Exception e) {
                status.setText("打开浏览器失败，请手动访问：" + ONLINE_URL);
            }
        }

        void doExport() {
            status.setText("正在导出内置离线包…");
            new SwingWorker<File, Void>() {
                protected File doInBackground() {
                    try {
                        return store.exportCore();
                    } catch (IOException e) {
                        return null;
                    }
                }

                protected void done() {
                    File f;
                    try {
                        f = get();
                    } catch (Exception e) {
                        f = null;
                    }
                    if (f == null) {
                        status.setText("导出失败：写不进目录，请把程序放到有写权限的文件夹");
                    } else {
                        status.setText("离线包已导出：" + f.getAbsolutePath() + "（" + (f.length() / 1024) + " KB）");
                    }
                }
            }.execute();
        }

        void doDownload() {
            // 装过就不再下第二次
            if (store.packReady()) {
                status.setText("扩展包已安装（" + store.packMeta() + "），检索时已合并，不用重复下载");
                syncPackButtons();
                return;
            }
            deletePack.setVisible(false);
            downloadPack.setVisible(false);
            status.setText("正在连接扩展包地址…");
            new SwingWorker<File, Integer>() {
                protected File doInBackground() throws IOException {
                    File part = new File(store.packFile.getParentFile(), "pack-dept.zip.part");
                    File dir = part.getParentFile();
                    if (dir != null && !dir.isDirectory()) dir.mkdirs();
                    HttpURLConnection c = (HttpURLConnection) new URL(PACK_URL).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setRequestProperty("User-Agent", "LawBox-Desktop/1.0");
                    try {
                        int code = c.getResponseCode();
                        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                        long total = c.getContentLengthLong();
                        InputStream in = c.getInputStream();
                        OutputStream os = new FileOutputStream(part);
                        try {
                            byte[] buf = new byte[1 << 16];
                            long done = 0;
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                os.write(buf, 0, n);
                                done += n;
                                if (total > 0) publish((int) (done * 100 / total));
                            }
                            os.flush();
                        } finally {
                            os.close();
                            in.close();
                        }
                    } finally {
                        c.disconnect();
                    }
                    if (part.length() < 1024 * 1024) {
                        part.delete();
                        throw new IOException("下载内容不完整");
                    }
                    store.importPack(part);
                    part.delete();
                    return store.packFile;
                }

                protected void process(List<Integer> ps) {
                    int v = ps.get(ps.size() - 1);
                    status.setText("下载扩展包… " + v + "%");
                }

                protected void done() {
                    try {
                        File f = get();
                        status.setText("扩展包已就绪：" + f.getAbsolutePath() + "（" + (f.length() / 1024 / 1024) + " MB），检索时自动合并");
                        syncPackButtons();
                    } catch (Exception e) {
                        status.setText("下载失败：" + e.getMessage() + "　可手动下载 zip 后用「导入扩展包」");
                        syncPackButtons();
                    }
                }
            }.execute();
        }

        void doImport() {
            JFileChooser fc = new JFileChooser();
            fc.setDialogTitle("选择扩展包 zip（lawbox-dept.zip）");
            if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
            final File picked = fc.getSelectedFile();
            new SwingWorker<File, Void>() {
                protected File doInBackground() {
                    try {
                        return store.importPack(picked);
                    } catch (IOException e) {
                        return null;
                    }
                }

                protected void done() {
                    File f;
                    try {
                        f = get();
                    } catch (Exception e) {
                        f = null;
                    }
                    if (f == null) {
                        status.setText("导入失败：文件不是有效的扩展包");
                    } else {
                        status.setText("扩展包已导入，检索时自动合并部门规章");
                        syncPackButtons();
                    }
                }
            }.execute();
        }

        void doDeletePack() {
            int r = JOptionPane.showConfirmDialog(this,
                    "删除后部门规章扩展包将不再参与检索，可随时重新下载。确定删除？",
                    "删除扩展包", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (r != JOptionPane.YES_OPTION) return;
            store.deletePack();
            syncPackButtons();
            status.setText("扩展包已删除");
        }

        /** 装了扩展包就只留「删除」，没装才给「下载」。一个包只能下一回。 */
        void syncPackButtons() {
            boolean ok = store.packReady();
            deletePack.setVisible(ok);
            downloadPack.setVisible(!ok);
            deletePack.getParent().revalidate();
            deletePack.getParent().repaint();
        }


        // ------------------------------------------------------------ 关于与手动检测更新

        void showAbout() {
            Object[] options = {"检测更新", "打开发布页", "关闭"};
            int c = JOptionPane.showOptionDialog(this,
                    new Object[]{
                            "法典检索 · 桌面版 " + currentVersion(),
                            "Apache License 2.0　·　© 2026 np7205750-web",
                            "github.com/np7205750-web/lawbox-app",
                            " ",
                            "安卓版安装包的官方签名证书 SHA-256：",
                            CERT_SHA256,
                            " ",
                            "点「检测更新」当场查一次 GitHub；没有新版本也会明确告诉你。"
                    },
                    "关于", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE,
                    null, options, options[2]);
            if (c == 0) checkUpdateManual();
            else if (c == 1) openUrl(RELEASES_URL);
        }

        /** 手动检测：不管有没有新版都给结论，不能一声不吭。 */
        void checkUpdateManual() {
            status.setText("正在检查更新…");
            new Thread(new Runnable() {
                public void run() {
                    final Updater.Release r = Updater.latest(currentVersion());
                    SwingUtilities.invokeLater(new Runnable() {
                        public void run() {
                            if (r == null) {
                                status.setText("检查更新失败：没连上 GitHub");
                                int k = JOptionPane.showOptionDialog(Frame.this,
                                        "没连上 GitHub，可能是网络问题。\n不影响离线检索，也可以到发布页手动下载。",
                                        "检查更新失败", JOptionPane.DEFAULT_OPTION,
                                        JOptionPane.WARNING_MESSAGE, null,
                                        new Object[]{"打开发布页", "关闭"}, "关闭");
                                if (k == 0) openUrl(RELEASES_URL);
                                return;
                            }
                            if (!r.newer) {
                                status.setText("已是最新版本 v" + currentVersion());
                                JOptionPane.showMessageDialog(Frame.this,
                                        "已是最新版本 v" + currentVersion()
                                                + "（GitHub 上最新 v" + r.version + "）。",
                                        "已是最新版本", JOptionPane.INFORMATION_MESSAGE);
                                return;
                            }
                            status.setText("发现新版本 " + r.version);
                            askUpdate(r);
                        }
                    });
                }
            }, "update-check-manual").start();
        }

        void openUrl(String url) {
            try {
                if (Desktop.isDesktopSupported()
                        && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                    Desktop.getDesktop().browse(new URL(url).toURI());
                    return;
                }
            } catch (Exception ignored) {
            }
            JOptionPane.showMessageDialog(this, "没打开浏览器，地址是：\n" + url,
                    "打开发布页", JOptionPane.INFORMATION_MESSAGE);
        }

        // ------------------------------------------------------------ 启动检查更新

        void checkUpdate() {
            new Thread(new Runnable() {
                public void run() {
                    final Updater.Release r = Updater.latest(currentVersion());
                    if (r != null && r.newer) {
                        SwingUtilities.invokeLater(new Runnable() {
                            public void run() {
                                askUpdate(r);
                            }
                        });
                    }
                }
            }, "update-check").start();
        }

        void askUpdate(final Updater.Release r) {
            int c = JOptionPane.showConfirmDialog(this,
                    "发现新版本 " + r.version + "（当前 " + currentVersion() + "）\n\n"
                            + "更新会下载约 9 MB 的 " + (osTag().equals("windows") ? "Windows zip"
                                    : osTag().equals("macos") ? "macOS zip" : "Linux tar.gz")
                            + "，下载完成后" + (osTag().equals("windows") ? "自动替换并重启" : "提示你解压覆盖")
                            + "；\n"
                            + "你也可以选择稍后，在 Releases 页面手动下载。",
                    "发现新版本", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
            if (c != JOptionPane.YES_OPTION) return;
            startUpdate(r);
        }

        void startUpdate(final Updater.Release r) {
            status.setText("正在下载 " + r.version + "…");
            new SwingWorker<File, Integer>() {
                protected File doInBackground() throws IOException {
                    File dir = new File(store.home, "update");
                    if (!dir.isDirectory()) dir.mkdirs();
                    File zip = new File(dir, assetFileName(r.version));
                    File part = new File(dir, zip.getName() + ".part");
                    HttpURLConnection c = (HttpURLConnection) new URL(r.assetUrl).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(120000);
                    c.setRequestProperty("User-Agent", "LawBox-Desktop/" + APP_VERSION);
                    try {
                        int code = c.getResponseCode();
                        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                        long total = c.getContentLengthLong();
                        InputStream in = c.getInputStream();
                        OutputStream os = new FileOutputStream(part);
                        try {
                            byte[] buf = new byte[1 << 16];
                            long done = 0;
                            int n;
                            while ((n = in.read(buf)) > 0) {
                                os.write(buf, 0, n);
                                done += n;
                                if (total > 0) publish((int) (done * 100 / total));
                            }
                            os.flush();
                        } finally {
                            os.close();
                            in.close();
                        }
                    } finally {
                        c.disconnect();
                    }
                    if (part.length() < 1024 * 1024) {
                        part.delete();
                        throw new IOException("下载不完整");
                    }
                    if (zip.exists()) zip.delete();
                    if (!part.renameTo(zip)) throw new IOException("无法写入更新包");
                    return zip;
                }

                protected void process(List<Integer> ps) {
                    status.setText("正在下载 " + r.version + "… " + ps.get(ps.size() - 1) + "%");
                }

                protected void done() {
                    File zip;
                    try {
                        zip = get();
                    } catch (Exception e) {
                        status.setText("更新下载失败：" + e.getMessage() + "　可到 Releases 手动下载");
                        return;
                    }
                    int c = JOptionPane.showConfirmDialog(Frame.this,
                            "已下载 " + r.version + "，现在替换并重启？\n\n替换时程序会退出，"
                                    + "几秒后自动重新打开，离线库和设置都在原目录，不会丢。",
                            "准备就绪", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (c != JOptionPane.YES_OPTION) {
                        status.setText("更新包已保存在：" + zip.getAbsolutePath());
                        return;
                    }
                    Updater.apply(Frame.this, zip, store.home);
                }
            }.execute();
        }

        void style(AbstractButton b, boolean primary) {
            b.setFont(font(Font.PLAIN, 13));
            b.setFocusPainted(false);
            b.setCursor(new Cursor(Cursor.HAND_CURSOR));
            b.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(primary ? GOLD : new Color(0xD9CFB4)),
                    new EmptyBorder(7, 14, 7, 14)));
            b.setBackground(primary ? GOLD : CARD);
            b.setForeground(primary ? Color.WHITE : INK);
            b.setOpaque(true);
        }

        final class Renderer extends JPanel implements ListCellRenderer<Hit> {
            final JLabel head = new JLabel();
            final JLabel body = new JLabel();
            final JLabel badge = new JLabel();

            Renderer() {
                setLayout(new BorderLayout(0, 3));
                setBorder(new EmptyBorder(9, 10, 9, 10));
                head.setFont(font(Font.BOLD, 13));
                head.setForeground(GOLD);
                body.setFont(font(Font.PLAIN, 12));
                body.setForeground(new Color(0x4A4438));
                badge.setFont(font(Font.PLAIN, 11));
                badge.setForeground(new Color(0x9A8F79));
                JPanel top = new JPanel(new BorderLayout());
                top.setOpaque(false);
                top.add(head, BorderLayout.CENTER);
                top.add(badge, BorderLayout.EAST);
                add(top, BorderLayout.NORTH);
                add(body, BorderLayout.CENTER);
            }

            public Component getListCellRendererComponent(JList<? extends Hit> l, Hit h, int i,
                                                          boolean selected, boolean focus) {
                head.setText(h.headline());
                body.setText("<html><body style='width:640px'>" + escape(h.snippet(120)) + "</body></html>");
                badge.setText(h.fromPack ? "扩展包" : "");
                if (selected) {
                    setBackground(new Color(0xF3E9CD));
                } else {
                    setBackground(i % 2 == 0 ? CARD : new Color(0xFCF8EE));
                }
                setOpaque(true);
                return this;
            }
        }
    }


    // ---------------------------------------------------------------- 更新检查

    static String currentVersion() {
        return System.getProperty("lawbox.appversion", APP_VERSION);
    }

    static int cliCheckUpdate() {
        Updater.Release r = Updater.latest(currentVersion());
        if (r == null) {
            System.out.println("检查失败（无网络或接口异常）；正式启动时会静默跳过，不影响离线使用");
            return 1;
        }
        System.out.println("当前版本 " + currentVersion() + "　最新版本 " + r.version
                + "　有更新=" + r.newer);
        System.out.println("下载地址 " + r.assetUrl);
        return 0;
    }

    /** 查最新 Release、挑出桌面版 zip、必要时替换自身并重启。 */
    static final class Updater {
        static final class Release {
            String version = "";
            String assetUrl = "";
            boolean newer;
        }

        static Release latest(String current) {
            Release r = fromRedirect(current);
            if (r != null && (!r.newer || headOk(r.assetUrl))) return r;
            return fromApi(current);
        }

        /** GitHub 的 releases/latest 会 302 到 /releases/tag/vX.Y.Z，跟着它就能拿到版本号，
         *  不消耗 API 配额，也不会被 60 次/小时的匿名限流挡住。 */
        static Release fromRedirect(String current) {
            try {
                String url = "https://github.com/np7205750-web/lawbox-app/releases/latest";
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", "LawBox-Desktop/" + APP_VERSION);
                try {
                    int code = c.getResponseCode();
                    if (code < 300 || code >= 400) return null;
                    String loc = c.getHeaderField("Location");
                    if (loc == null) return null;
                    int i = loc.indexOf("/releases/tag/");
                    if (i < 0) return null;
                    String tag = loc.substring(i + 14).trim();
                    if (tag.endsWith("/")) tag = tag.substring(0, tag.length() - 1);
                    if (tag.length() == 0) return null;
                    Release r = new Release();
                    r.version = tag.startsWith("v") ? tag.substring(1) : tag;
                    r.newer = cmp(r.version, current) > 0;
                    r.assetUrl = "https://github.com/np7205750-web/lawbox-app/releases/download/"
                            + tag + "/" + assetFileName(r.version);
                    return r;
                } finally {
                    c.disconnect();
                }
            } catch (Exception e) {
                return null;
            }
        }

        /** 猜出来的附件地址不一定真的存在，HEAD 一次确认。 */
        static boolean headOk(String url) {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(true);
                c.setRequestMethod("HEAD");
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", "LawBox-Desktop/" + APP_VERSION);
                return c.getResponseCode() == 200;
            } catch (Exception e) {
                return false;
            } finally {
                if (c != null) c.disconnect();
            }
        }

        static Release fromApi(String current) {
            try {
                String json = http(API);
                String tag = pick(json, "tag_name");
                if (tag == null) return null;
                Release r = new Release();
                r.version = tag.startsWith("v") ? tag.substring(1) : tag;
                r.newer = cmp(r.version, current) > 0;
                r.assetUrl = assetZip(json);
                if (r.assetUrl == null) return null;
                return r;
            } catch (Exception e) {
                return null;
            }
        }

        static String http(String url) throws IOException {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "LawBox-Desktop/" + APP_VERSION);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            try {
                int code = c.getResponseCode();
                if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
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

        /** 只认桌面版 zip，避免把 APK 当更新包。 */
        static String assetZip(String json) {
            int from = 0;
            while (true) {
                int i = json.indexOf("\"browser_download_url\"", from);
                if (i < 0) return null;
                String url = pick(json.substring(i), "browser_download_url");
                if (url == null) return null;
                String name = url.substring(url.lastIndexOf('/') + 1);
                if (name.startsWith("lawbox-desktop-") && name.endsWith(osTag().equals("linux")
                        ? "-linux.tar.gz" : "-" + osTag() + ".zip")) return url;
                from = i + 22;
            }
        }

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

        static int num(String s) {
            int v = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch < '0' || ch > '9') break;
                v = v * 10 + (ch - '0');
            }
            return v;
        }

        /** 写一个等待后解压覆盖、再重新启动的批处理，然后退出当前进程。 */
        static void apply(Frame f, File zip, File appDir) {
            if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
                String how = osTag().equals("macos")
                        ? "解压后把 LawBox.app 拖进「应用程序」覆盖旧的，或用 Start-LawBox.command 启动。"
                        : "解压后覆盖当前程序目录（data/ 与 离线包/ 不受影响），再 sh run.sh 启动。";
                Object[] opts = {"打开所在文件夹", "打开下载页", "关闭"};
                int c = JOptionPane.showOptionDialog(f,
                        "新版本已下载到：\n" + zip.getAbsolutePath() + "\n\n" + how,
                        "手动更新", JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE,
                        null, opts, opts[2]);
                if (c == 0) {
                    try {
                        Desktop.getDesktop().open(zip.getParentFile());
                    } catch (Exception ignored) {
                    }
                } else if (c == 1) {
                    try {
                        Desktop.getDesktop().browse(new URL(RELEASES_URL).toURI());
                    } catch (Exception ignored) {
                    }
                }
                return;
            }
            File tmp = new File(new File(appDir, "update"), "tmp");
            tmp.mkdirs();
            String script = "@echo off\r\n"
                    + "chcp 936 >nul\r\n"
                    + "ping -n 3 127.0.0.1 >nul\r\n"
                    + "powershell -NoProfile -ExecutionPolicy Bypass -Command "
                    + "\"Expand-Archive -LiteralPath '" + zip.getAbsolutePath()
                    + "' -DestinationPath '" + tmp.getAbsolutePath() + "' -Force\"\r\n"
                    + "xcopy \"" + new File(tmp, "lawbox-desktop").getAbsolutePath()
                    + "\\*\" \"" + appDir.getAbsolutePath() + "\\\" /E /Y /Q >nul\r\n"
                    + "start \"\" \"" + new File(appDir, "启动.bat").getAbsolutePath() + "\"\r\n"
                    + "timeout /t 3 >nul\r\n"
                    + "rd /s /q \"" + tmp.getAbsolutePath() + "\"\r\n"
                    + "del \"" + zip.getAbsolutePath() + "\"\r\n";
            File bat = new File(System.getProperty("java.io.tmpdir", "."), "lawbox-update.bat");
            try {
                OutputStream os = new FileOutputStream(bat);
                try {
                    byte[] body;
                    try {
                        body = script.getBytes("GBK");
                    } catch (UnsupportedEncodingException e) {
                        body = script.getBytes("UTF-8");
                    }
                    os.write(body);
                    os.flush();
                } finally {
                    os.close();
                }
                Runtime.getRuntime().exec(new String[]{"cmd", "/c", "start", "", bat.getAbsolutePath()});
                System.exit(0);
            } catch (IOException e) {
                JOptionPane.showMessageDialog(f,
                        "自动替换失败：" + e.getMessage() + "\n请手动解压：\n" + zip.getAbsolutePath(),
                        "需要手动更新", JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    // ---------------------------------------------------------------- 工具

    static File homeDir() {
        String prop = System.getProperty("lawbox.home");
        if (prop != null && prop.length() > 0) return new File(prop);
        try {
            File jar = new File(Frame.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            File dir = jar.isFile() ? jar.getParentFile() : jar;
            if (dir != null && dir.isDirectory()) return dir;
        } catch (Exception ignored) {
        }
        return new File(".");
    }

    static Font font(int style, int size) {
        String[] prefer = {"Microsoft YaHei UI", "Microsoft YaHei", "PingFang SC",
                "Noto Sans CJK SC", "Source Han Sans SC", "SimHei"};
        java.util.Set<String> have = new java.util.HashSet<String>(
                java.util.Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment()
                        .getAvailableFontFamilyNames()));
        for (String name : prefer) {
            if (have.contains(name)) return new Font(name, style, size);
        }
        return new Font("SansSerif", style, size);
    }

    static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static BufferedReader open(File f) throws IOException {
        return open(new FileInputStream(f), 1 << 16);
    }

    static BufferedReader open(FileInputStream in, int buf) throws IOException {
        return new BufferedReader(new InputStreamReader(new GZIPInputStream(in), "UTF-8"), buf);
    }

    static void closeQuietly(Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (IOException ignored) {
            }
        }
    }

    static void copy(File src, File dst) throws IOException {
        InputStream in = new FileInputStream(src);
        try {
            OutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }

    /** 命令行自检：不启界面，直接跑一次检索，用于验证语料与匹配逻辑。 */
    static int runSelfTest(String query) {
        Store s = new Store(homeDir());
        if (!s.coreReady()) {
            System.out.println("FAIL 缺少 data/clauses.tsv.gz 或 data/laws.tsv");
            return 1;
        }
        long t0 = System.currentTimeMillis();
        s.loadIndex();
        List<Hit> hits;
        try {
            hits = s.search(query, 500, null);
        } catch (IOException e) {
            System.out.println("FAIL 检索异常：" + e);
            return 1;
        }
        long ms = System.currentTimeMillis() - t0;
        System.out.println("库：" + s.meta + "　扩展包：" + (s.packReady() ? s.packMeta() : "未安装"));
        System.out.println("查询「" + query + "」命中 " + hits.size() + " 条，耗时 " + ms + " ms");
        if (hits.isEmpty()) return 2;
        System.out.println("首条：" + hits.get(0).headline());
        System.out.println("正文：" + hits.get(0).snippet(80));
        return 0;
    }

    static final class Ints {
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
