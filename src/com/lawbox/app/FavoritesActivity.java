package com.lawbox.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * 收藏页：独立的收藏夹，首页底部「我的收藏」进来。
 * 只读本机数据，删一条或清空都在这里做。
 */
public class FavoritesActivity extends Activity {

    private Favorites fav;
    private LinearLayout list;
    private TextView count;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Integrity.guard(this)) {
            setContentView(new android.widget.FrameLayout(this));
            return;
        }
        fav = new Favorites(this);
        setContentView(buildUi());
        render();
    }

    private View buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Theme.BG);
        scroll.setFillViewport(true);

        LinearLayout page = Ui.column(this);
        page.setPadding(Theme.dp(this, 16), Theme.dp(this, 24),
                Theme.dp(this, 16), Theme.dp(this, 28));
        scroll.addView(page, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout head = Ui.row(this);
        TextView back = Ui.chip(this, "‹ 返回");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        TextView title = Ui.text(this, "我的收藏", 20f, Theme.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Theme.dp(this, 12);
        head.addView(title, tlp);
        Ui.add(page, head, 0);

        count = Ui.text(this, "", 12.5f, Theme.TEXT_DIM);
        Ui.add(page, count, 8);

        list = Ui.column(this);
        Ui.add(page, list, 14);
        return scroll;
    }

    private void render() {
        list.removeAllViews();
        List<LawStore.Hit> all = fav.all();
        if (all.isEmpty()) {
            count.setText("还没有收藏");
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, "收藏夹是空的", 14.5f, Theme.TEXT, true));
            TextView t = Ui.text(this,
                    "查条文时点开一条，详情里点「收藏」，就会存到这里。\n"
                            + "收藏只保存在本机，不联网、不上传。", 13f, Theme.TEXT_DIM);
            Ui.add(card, t, 8);
            Ui.add(list, card, 0);
            return;
        }

        count.setText("共 " + all.size() + " 条 · 只存本机，不联网");

        LinearLayout bar = Ui.row(this);
        TextView clearAll = Ui.chip(this, "清空收藏");
        clearAll.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                new AlertDialog.Builder(FavoritesActivity.this)
                        .setTitle("清空收藏？")
                        .setMessage("清空后这些条文需要重新收藏，法条本身不受影响。")
                        .setPositiveButton("清空", new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                fav.clear();
                                render();
                                Ui.toast(FavoritesActivity.this, "收藏已清空");
                            }
                        })
                        .setNegativeButton("取消", null)
                        .show();
            }
        });
        bar.addView(clearAll);
        Ui.add(list, bar, 0);

        for (final LawStore.Hit h : all) {
            LinearLayout card = Ui.card(this);
            card.addView(Ui.text(this, h.law, 15f, Theme.TEXT, true));
            TextView meta = Ui.text(this,
                    h.no + " · " + h.chapter + (h.fromPack ? " · 扩展" : ""), 12f, Theme.TEXT_DIM);
            Ui.add(card, meta, 4);

            final TextView body = Ui.text(this, h.text, 13.5f, Theme.TEXT);
            body.setMaxLines(3);
            body.setEllipsize(TextUtils.TruncateAt.END);
            Ui.add(card, body, 8);

            LinearLayout row = Ui.row(this);
            final TextView more = Ui.text(this, "展开全文 ›", 12.5f, Theme.ACCENT_PRESSED, true);
            more.setOnClickListener(new View.OnClickListener() {
                boolean open = false;

                public void onClick(View v) {
                    open = !open;
                    body.setMaxLines(open ? Integer.MAX_VALUE : 3);
                    body.setEllipsize(open ? null : TextUtils.TruncateAt.END);
                    more.setText(open ? "收起 ‹" : "展开全文 ›");
                }
            });
            row.addView(more, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView copy = Ui.text(this, "复制", 12.5f, Theme.ACCENT_PRESSED, true);
            copy.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Ui.copy(FavoritesActivity.this, h.law + "\n" + h.no + "\n" + h.text);
                }
            });
            row.addView(copy);

            TextView del = Ui.text(this, "移出收藏", 12.5f, Theme.TEXT_DIM, true);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = Theme.dp(this, 14);
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    fav.remove(h.law, h.no);
                    render();
                    Ui.toast(FavoritesActivity.this, "已移出收藏");
                }
            });
            row.addView(del, dlp);

            Ui.add(card, row, 10);
            Ui.add(list, card, 10);
        }
    }
}
