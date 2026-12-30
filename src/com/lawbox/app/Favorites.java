package com.lawbox.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.util.ArrayList;
import java.util.List;

/**
 * 收藏夹：只存在本机（SharedPreferences），不联网、不上传。
 * 每条按「法规名 + 条号」去重，新收藏的放最前面。
 */
public final class Favorites {

    private static final String PREF = "lawbox_favorites";
    private static final String KEY = "items";
    private static final char SEP = '\u0001';

    private final SharedPreferences sp;

    public Favorites(Context c) {
        sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static String id(String law, String no) {
        return law + SEP + no;
    }

    public List<LawStore.Hit> all() {
        List<LawStore.Hit> out = new ArrayList<LawStore.Hit>();
        for (String line : raw().split("\n")) {
            if (line.length() == 0) continue;
            String s;
            try {
                s = new String(Base64.decode(line, Base64.NO_WRAP), "UTF-8");
            } catch (Exception e) {
                continue;
            }
            String[] p = s.split("\u0001", -1);
            if (p.length < 4) continue;
            LawStore.Hit h = new LawStore.Hit();
            h.law = p[0];
            h.chapter = p[1];
            h.no = p[2];
            h.text = p[3];
            h.fromPack = p.length > 4 && "1".equals(p[4]);
            out.add(h);
        }
        return out;
    }

    public int size() {
        return all().size();
    }

    public boolean has(String law, String no) {
        String id = id(law, no);
        for (LawStore.Hit h : all()) {
            if (id(h.law, h.no).equals(id)) return true;
        }
        return false;
    }

    /** 收藏，返回 true 表示是新增；已在收藏里则不改动。 */
    public boolean add(LawStore.Hit h) {
        if (has(h.law, h.no)) return false;
        StringBuilder sb = new StringBuilder();
        sb.append(line(h)).append('\n').append(raw());
        sp.edit().putString(KEY, sb.toString()).apply();
        return true;
    }

    public void remove(String law, String no) {
        String id = id(law, no);
        StringBuilder sb = new StringBuilder();
        for (LawStore.Hit h : all()) {
            if (id(h.law, h.no).equals(id)) continue;
            if (sb.length() > 0) sb.append('\n');
            sb.append(line(h));
        }
        sp.edit().putString(KEY, sb.toString()).apply();
    }

    public void clear() {
        sp.edit().remove(KEY).apply();
    }

    private String raw() {
        return sp.getString(KEY, "");
    }

    private static String line(LawStore.Hit h) {
        String s = h.law + SEP + h.chapter + SEP + h.no + SEP + h.text + SEP
                + (h.fromPack ? "1" : "0");
        try {
            return Base64.encodeToString(s.getBytes("UTF-8"), Base64.NO_WRAP);
        } catch (Exception e) {
            return Base64.encodeToString(s.getBytes(), Base64.NO_WRAP);
        }
    }
}
