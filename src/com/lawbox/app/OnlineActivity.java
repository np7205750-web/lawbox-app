package com.lawbox.app;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 在线模式：直接打开国家法律法规数据库，检索官方最新文本。 */
public class OnlineActivity extends Activity {

    private WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Theme.BG);

        LinearLayout bar = Ui.row(this);
        bar.setBackgroundColor(Theme.CARD);
        bar.setPadding(Theme.dp(this, 12), Theme.dp(this, 14), Theme.dp(this, 12), Theme.dp(this, 14));

        TextView back = Ui.text(this, "‹ 返回", 15f, Theme.TEXT, true);
        back.setPadding(Theme.dp(this, 8), Theme.dp(this, 4), Theme.dp(this, 8), Theme.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        bar.addView(back);

        TextView title = Ui.text(this, "在线检索 · 国家法律法规数据库", 14.5f, Theme.TEXT, true);
        title.setPadding(Theme.dp(this, 12), 0, 0, 0);
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView reload = Ui.text(this, "刷新", 14f, Theme.TEXT_DIM);
        reload.setPadding(Theme.dp(this, 8), Theme.dp(this, 4), Theme.dp(this, 8), Theme.dp(this, 4));
        reload.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                web.reload();
            }
        });
        bar.addView(reload);
        page.addView(bar);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        web.setWebViewClient(new WebViewClient());
        page.addView(web, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(page);
        web.loadUrl("https://flk.npc.gov.cn/");
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
