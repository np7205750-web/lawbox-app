package com.lawbox.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

public class MainActivity extends Activity {

    private final Handler ui = new Handler(Looper.getMainLooper());

    private LawStore store;
    private Favorites fav;
    private EditText input;
    private LinearLayout results;
    private TextView status;
    private TextView packState;
    private TextView packBtn;
    private ScrollView scroll;
    private String lastQuery = "";
    private boolean busy = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // 第一件事：这份程序是不是官方签名的那份。不是就只留一个警告窗，别的什么都不做。
        if (!Integrity.guard(this)) {
            setContentView(new View(this));
            return;
        }
        // 没有「安装未知应用」权限的话，打开应用就先带去设置页，并提示一句
        UpdateChecker.ensureInstallPermission(this);
        store = new LawStore(this);
        fav = new Favorites(this);
        setContentView(buildUi());
        showPackState();
        welcome();
        UpdateChecker.checkOnStart(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 系统设置里开完「安装未知应用」回来，继续装校验通过的包
        UpdateChecker.onResume(this);
        // 从收藏页回来，底部条目的条数要跟着变
        if (favEntry != null) refreshFavEntry();
    }

    @Override
    protected void onPause() {
        super.onPause();
        UpdateChecker.onPause();
    }

    @Override
    protected void onDestroy() {
        UpdateChecker.cleanup();
        super.onDestroy();
    }

    private View buildUi() {
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.BG);
        scroll.setFillViewport(true);

        LinearLayout page = Ui.column(this);
        page.setPadding(Theme.dp(this, 16), Theme.dp(this, 24),
                Theme.dp(this, 16), Theme.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 抬头
        TextView title = Ui.text(this, "法典检索", 27f, Theme.TEXT, true);
        page.addView(title);
        TextView sub = Ui.text(this,
                "离线全文检索 · 内置 " + store.coreLaws() + " 部法规", 13f, Theme.TEXT_DIM);
        Ui.add(page, sub, 4);

        // 检索
        LinearLayout box = Ui.card(this);
        input = Ui.input(this, "关键词，空格分隔多个（如 善意取得 动产）", 1);
        input.setSingleLine(true);
        box.addView(input);

        LinearLayout row = Ui.row(this);
        TextView go = Ui.button(this, "检索", true);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                doSearch();
            }
        });
        row.addView(go, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView clear = Ui.button(this, "清空", false);
        clear.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                input.setText("");
                results.removeAllViews();
                welcome();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = Theme.dp(this, 8);
        row.addView(clear, clp);
        Ui.add(box, row, 10);
        Ui.add(page, box, 16);

        // 离线包与在线模式
        LinearLayout tools = Ui.card(this);
        TextView toolsTitle = Ui.text(this, "检索范围与数据", 14.5f, Theme.TEXT, true);
        tools.addView(toolsTitle);

        packState = Ui.text(this, "", 12.5f, Theme.TEXT_DIM);
        Ui.add(tools, packState, 6);

        LinearLayout chips = Ui.row(this);
        TextView online = Ui.chip(this, "在线检索");
        online.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                openOnline();
            }
        });
        chips.addView(online);

        TextView export = Ui.chip(this, "导出离线包");
        export.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                exportCore();
            }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.leftMargin = Theme.dp(this, 8);
        chips.addView(export, elp);

        packBtn = Ui.chip(this, "下载扩展包");
        packBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onPackClick();
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = Theme.dp(this, 8);
        chips.addView(packBtn, plp);
        Ui.add(tools, chips, 10);

        TextView note = Ui.text(this,
                "内置包随安装包离线可用，无需联网；扩展包含部门规章 12 MB，下载后合并进检索范围。",
                12f, Theme.TEXT_DIM);
        Ui.add(tools, note, 10);
        Ui.add(page, tools, 12);

        // 结果
        status = Ui.text(this, "", 13f, Theme.TEXT_DIM, true);
        Ui.add(page, status, 18);

        results = Ui.column(this);
        Ui.add(page, results, 10);

        TextView foot = Ui.text(this,
                "数据来源：国家法律法规数据库公开文本（LawRefBook 整理）。法律法规不受著作权保护。",
                11.5f, Theme.TEXT_DIM);
        Ui.add(page, foot, 20);

        // 收藏与关于各占一页，首页底部只留两个入口
        LinearLayout entries = Ui.row(this);
        favEntry = Ui.text(this, "", 12.5f, Theme.ACCENT_PRESSED, true);
        favEntry.setPadding(0, Theme.dp(this, 14), 0, 0);
        favEntry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FavoritesActivity.class));
            }
        });
        entries.addView(favEntry, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView about = Ui.text(this, "关于 · v" + versionName(this) + " ›",
                12.5f, Theme.ACCENT_PRESSED, true);
        about.setGravity(android.view.Gravity.RIGHT);
        about.setPadding(0, Theme.dp(this, 14), 0, 0);
        about.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, AboutActivity.class));
            }
        });
        entries.addView(about, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(entries);
        refreshFavEntry();
        return scroll;
    }

    private TextView favEntry;

    private void refreshFavEntry() {
        int n = fav == null ? 0 : fav.size();
        favEntry.setText(n > 0 ? "我的收藏 " + n + " ›" : "我的收藏 ›");
    }

    private String versionName(android.content.Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    private void welcome() {
        status.setText("");
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "怎么用", 14.5f, Theme.TEXT, true));
        TextView t = Ui.text(this,
                "一个词也能搜，多个词用空格分开，全部命中才显示。\n"
                        + "例：善意取得 / 表见代理 相对人 / 故意杀人 自首\n"
                        + "结果按法律名称 + 条号排列，点开看全文，可复制。", 13f, Theme.TEXT_DIM);
        Ui.add(card, t, 8);
        Ui.add(results, card, 0);
    }

    private void doSearch() {
        final String q = input.getText().toString().trim();
        if (q.isEmpty()) {
            Ui.toast(this, "先输入关键词");
            return;
        }
        if (busy) {
            Ui.toast(this, "上一次检索还在跑");
            return;
        }
        busy = true;
        lastQuery = q;
        results.removeAllViews();
        status.setText("检索中…");
        final long t0 = System.currentTimeMillis();

        new Thread(new Runnable() {
            public void run() {
                final List<LawStore.Hit> r = store.search(q, 400, new LawStore.Progress() {
                    public void onScanned(final int scanned, final int found) {
                        ui.post(new Runnable() {
                            public void run() {
                                status.setText("已扫描 " + (scanned / 1000) + " 千条 · 命中 " + found);
                            }
                        });
                    }
                });
                final long cost = System.currentTimeMillis() - t0;
                ui.post(new Runnable() {
                    public void run() {
                        busy = false;
                        renderHits(q, r, cost);
                    }
                });
            }
        }).start();
    }

    private void renderHits(String q, List<LawStore.Hit> r, long cost) {
        results.removeAllViews();
        if (r.isEmpty()) {
            status.setText("没有命中");
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, "「" + q + "」没有找到条文", 14.5f, Theme.TEXT, true));
            TextView t = Ui.text(this,
                    "试试更短的词，或者去掉修饰语。\n"
                            + "离线库只有法律、行政法规、司法解释"
                            + (store.packReady() ? "与部门规章。" : "；部门规章需要下载扩展包。"),
                    13f, Theme.TEXT_DIM);
            Ui.add(card, t, 8);
            Ui.add(results, card, 0);
            return;
        }
        String scope = store.packReady()
                ? "内置 + 扩展 " + store.packLaws() + " 部"
                : "内置库";
        status.setText("命中 " + r.size() + " 条 · " + cost + " ms · " + scope);

        int show = Math.min(r.size(), 80);
        for (int i = 0; i < show; i++) {
            final LawStore.Hit h = r.get(i);
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, h.law, 15f, Theme.TEXT, true));
            TextView meta = Ui.text(this,
                    h.no + " · " + h.chapter + (h.fromPack ? " · 扩展" : ""), 12f, Theme.TEXT_DIM);
            Ui.add(card, meta, 4);
            TextView body = Ui.text(this, h.text, 13.5f, Theme.TEXT);
            body.setMaxLines(4);
            body.setEllipsize(TextUtils.TruncateAt.END);
            Ui.add(card, body, 8);
            card.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    showDetail(h);
                }
            });
            Ui.add(results, card, 10);
        }
        if (r.size() > show) {
            TextView more = Ui.text(this,
                    "只显示前 " + show + " 条，加关键词可缩小范围", 12f, Theme.TEXT_DIM);
            Ui.add(results, more, 12);
        }
    }

    private void showDetail(final LawStore.Hit h) {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, h.law, 17f, Theme.TEXT, true));
        TextView meta = Ui.text(this, h.no + " · " + h.chapter, 12.5f, Theme.TEXT_DIM);
        Ui.add(card, meta, 4);
        TextView body = Ui.text(this, h.text, 15f, Theme.TEXT);
        body.setLineSpacing(Theme.dp(this, 5), 1f);
        Ui.add(card, body, 12);

        LinearLayout row = Ui.row(this);
        TextView copy = Ui.button(this, "复制全文", true);
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Ui.copy(MainActivity.this, h.law + "\n" + h.no + "\n" + h.text);
            }
        });
        row.addView(copy, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final boolean[] on = new boolean[]{fav.has(h.law, h.no)};
        final TextView star = Ui.button(this, on[0] ? "已收藏" : "收藏", false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        slp.leftMargin = Theme.dp(this, 8);
        row.addView(star, slp);
        star.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (on[0]) {
                    fav.remove(h.law, h.no);
                    on[0] = false;
                    star.setText("收藏");
                    Ui.toast(MainActivity.this, "已移出收藏");
                } else {
                    fav.add(h);
                    on[0] = true;
                    star.setText("已收藏");
                    Ui.toast(MainActivity.this, "已收藏，底部「我的收藏」里查看");
                }
                if (favEntry != null) refreshFavEntry();
            }
        });
        Ui.add(card, row, 14);

        TextView back = Ui.text(this, "‹ 返回结果", 12.5f, Theme.ACCENT_PRESSED, true);
        back.setPadding(0, Theme.dp(this, 12), 0, 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                results.removeViewAt(0);
            }
        });
        Ui.add(card, back, 0);

        results.addView(card, 0);
        scroll.post(new Runnable() {
            public void run() {
                scroll.smoothScrollTo(0, 0);
            }
        });
    }

    private void showPackState() {
        if (store.packReady()) {
            packState.setText("当前：内置 " + store.coreLaws() + " 部（" + store.coreMeta() + "）+ 扩展 "
                    + store.packLaws() + " 部（" + store.packMeta() + "），检索时自动合并");
            packBtn.setText("扩展包已安装");
        } else {
            packState.setText("当前：仅内置 " + store.coreLaws() + " 部法规（" + store.coreMeta() + "）");
            packBtn.setText("下载扩展包 12MB");
        }
    }

    private void onPackClick() {
        // 已装过就不给再下一次，只留「删除」这一个出口
        if (store.packReady()) {
            new AlertDialog.Builder(this)
                    .setTitle("删除扩展包？")
                    .setMessage("删除后部门规章不再参与检索，内置库不受影响。")
                    .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int w) {
                            store.deletePack();
                            showPackState();
                            Ui.toast(MainActivity.this, "扩展包已删除");
                        }
                    })
                    .setNegativeButton("取消", null)
                    .show();
            return;
        }
        if (busy) {
            Ui.toast(this, "先等检索结束");
            return;
        }
        if (LawStore.isDownloading()) {
            Ui.toast(this, "扩展包正在下载，别重复点");
            return;
        }
        busy = true;
        packBtn.setText("下载中…");
        packState.setText("正在下载扩展包…");
        new Thread(new Runnable() {
            public void run() {
                String err = null;
                try {
                    store.downloadPack(LawStore.PACK_URL, new LawStore.ByteProgress() {
                        public void onBytes(final long done, final long total) {
                            ui.post(new Runnable() {
                                public void run() {
                                    String t = total > 0
                                            ? (done * 100 / total) + "%"
                                            : (done / 1024 / 1024) + " MB";
                                    packState.setText("正在下载扩展包 " + t);
                                }
                            });
                        }
                    });
                } catch (final Exception e) {
                    err = e.getMessage();
                }
                final String ferr = err;
                ui.post(new Runnable() {
                    public void run() {
                        busy = false;
                        showPackState();
                        if (ferr == null) {
                            Ui.toast(MainActivity.this, "扩展包已安装，检索自动包含部门规章");
                        } else if ("扩展包已安装，不用重复下载".equals(ferr)
                                || "扩展包正在下载中，请稍等".equals(ferr)) {
                            Ui.toast(MainActivity.this, ferr);
                        } else {
                            packState.setText("下载失败：" + ferr);
                        }
                    }
                });
            }
        }).start();
    }

    private void exportCore() {
        new Thread(new Runnable() {
            public void run() {
                try {
                    final File f = store.exportCore();
                    ui.post(new Runnable() {
                        public void run() {
                            long mb = f.length() / 1024 / 1024;
                            new AlertDialog.Builder(MainActivity.this)
                                    .setTitle("离线包已导出")
                                    .setMessage("路径：\n" + f.getAbsolutePath() + "\n\n大小：" + mb
                                            + " MB（gzip 压缩的条文库，可备份或分享给同学）")
                                    .setPositiveButton("知道了", null)
                                    .show();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            Ui.toast(MainActivity.this, "导出失败：" + e.getMessage());
                        }
                    });
                }
            }
        }).start();
    }

    private void openOnline() {
        Intent i = new Intent(this, OnlineActivity.class);
        i.putExtra("q", lastQuery);
        startActivity(i);
    }
}
