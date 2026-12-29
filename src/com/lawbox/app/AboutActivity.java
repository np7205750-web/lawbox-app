package com.lawbox.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * 关于页：版本号、检测更新、协议与出处。
 * 原来挤在首页底部的版本号和更新入口都搬到这里，首页只留一行「关于 · 检测更新」的入口。
 */
public class AboutActivity extends Activity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(buildUi());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 用户去系统设置里开了「安装未知应用」再回来，这里把压着的包接着装上
        UpdateChecker.onResume(this);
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

        // 抬头：返回 + 标题
        LinearLayout head = Ui.row(this);
        TextView back = Ui.chip(this, "‹ 返回");
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        head.addView(back);
        TextView title = Ui.text(this, "关于", 20f, Theme.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = Theme.dp(this, 12);
        head.addView(title, tlp);
        page.addView(head);

        // 版本与更新
        LinearLayout ver = Ui.card(this);
        Ui.add(ver, Ui.text(this, "法典检索", 19f, Theme.TEXT, true), 12);
        final TextView versionLine = Ui.text(this,
                "版本 v" + UpdateChecker.versionName(this), 14f, Theme.TEXT_DIM);
        Ui.add(ver, versionLine, 6);
        Ui.add(ver, Ui.text(this,
                "离线全文检索，不联网也能查；联网只用来检查更新和可选的在线上核对。",
                12.5f, Theme.TEXT_DIM), 8);

        TextView check = Ui.button(this, "检测更新", true);
        check.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                UpdateChecker.checkManual(AboutActivity.this);
            }
        });
        Ui.add(ver, check, 14);

        TextView releases = Ui.chip(this, "打开发布页");
        releases.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                open(UpdateChecker.RELEASES);
            }
        });
        Ui.add(ver, releases, 10);
        Ui.add(page, ver, 16);

        // 安装包校验说明
        LinearLayout guard = Ui.card(this);
        Ui.add(guard, Ui.text(this, "更新包校验", 14.5f, Theme.TEXT, true), 0);
        Ui.add(guard, Ui.text(this,
                "每次下载完更新包，程序先读安装包的签名证书，和内置的官方指纹比对：一致才继续装，"
                        + "不一致就直接删包并弹窗警告，防止被塞假冒安装包。", 12.5f, Theme.TEXT_DIM), 6);
        Ui.add(guard, Ui.text(this, "官方签名证书 SHA-256", 12f, Theme.TEXT, true), 12);
        Ui.add(guard, Ui.mono(this, wrapped(UpdateChecker.OFFICIAL_CERT_SHA256),
                10.5f, Theme.TEXT_DIM), 4);
        Ui.add(page, guard, 12);

        // 协议与出处
        LinearLayout lic = Ui.card(this);
        Ui.add(lic, Ui.text(this, "协议与出处", 14.5f, Theme.TEXT, true), 0);
        Ui.add(lic, Ui.text(this, "Apache License 2.0　·　© 2026 np7205750-web",
                12.5f, Theme.TEXT_DIM), 6);
        TextView repo = Ui.text(this, "github.com/np7205750-web/lawbox-app",
                12.5f, Theme.ACCENT_PRESSED, true);
        repo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                open(UpdateChecker.REPO);
            }
        });
        Ui.add(lic, repo, 8);
        Ui.add(lic, Ui.text(this,
                "改过的文件要注明改动；再分发需保留 LICENSE 与 NOTICE。", 12f, Theme.TEXT_DIM), 8);
        Ui.add(page, lic, 12);

        // 语料来源
        LinearLayout src = Ui.card(this);
        Ui.add(src, Ui.text(this, "数据来源", 14.5f, Theme.TEXT, true), 0);
        Ui.add(src, Ui.text(this,
                "法条文本取国家法律法规数据库公开数据（LawRefBook 整理）。"
                        + "法律法规不受著作权保护；Apache 2.0 只覆盖本项目自己写的代码。",
                12.5f, Theme.TEXT_DIM), 6);
        Ui.add(page, src, 12);

        return scroll;
    }

    /** 长指纹按 8 组一行折开，小屏也看得全。 */
    private static String wrapped(String hex) {
        String p = UpdateChecker.pretty(hex);
        String[] parts = p.split(":");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(i % 8 == 0 ? "\n" : ":");
            sb.append(parts[i]);
        }
        return sb.toString();
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Ui.toast(this, "没打开浏览器，地址是：" + url);
        }
    }
}
