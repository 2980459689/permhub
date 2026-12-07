package com.fish.permhub;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

public final class UiKit {

    public static final int C_BG = 0xFF0A1017;
    public static final int C_CARD = 0xFF141E29;
    public static final int C_CARD2 = 0xFF1C2937;
    public static final int C_TEXT = 0xFFE9F2F9;
    public static final int C_SUB = 0xFF7C93A8;
    public static final int C_ACC = 0xFF2FD3C2;
    public static final int C_WARN = 0xFFF2A03D;
    public static final int C_DANGER = 0xFFFF6B6B;

    private UiKit() {
    }

    public static int dp(Context c, float v) {
        return (int) (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()) + 0.5f);
    }

    public static GradientDrawable round(int color, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(radiusPx);
        return d;
    }

    public static GradientDrawable round(int color, int radiusPx, int strokeColor, int strokePx) {
        GradientDrawable d = round(color, radiusPx);
        d.setStroke(strokePx, strokeColor);
        return d;
    }

    public static TextView tv(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }

    public static View spacer(Context c) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        return v;
    }

    public static View gap(Context c, float dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dp)));
        return v;
    }

    // ---------------- 列表行 ----------------

    public static final class Row {
        public LinearLayout root;
        public TextView emoji;
        public ImageView icon;
        public TextView title;
        public TextView sub;
        public Switch sw;
        public TextView btn;
    }

    public static Row makeRow(Context c) {
        Row r = new Row();

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER_VERTICAL);
        root.setBackground(round(C_CARD, dp(c, 14)));
        root.setPadding(dp(c, 12), dp(c, 10), dp(c, 8), dp(c, 10));

        TextView emoji = tv(c, "", 20, C_TEXT, false);
        emoji.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(dp(c, 30), dp(c, 30));
        emoji.setLayoutParams(ep);
        emoji.setVisibility(View.GONE);
        root.addView(emoji);

        ImageView icon = new ImageView(c);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(c, 30), dp(c, 30));
        icon.setLayoutParams(ip);
        icon.setVisibility(View.GONE);
        root.addView(icon);

        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cp.leftMargin = dp(c, 10);
        cp.rightMargin = dp(c, 8);
        col.setLayoutParams(cp);

        TextView title = tv(c, "", 14.5f, C_TEXT, false);
        TextView sub = tv(c, "", 11.5f, C_SUB, false);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.topMargin = dp(c, 3);
        sub.setLayoutParams(sp);

        col.addView(title);
        col.addView(sub);
        root.addView(col);

        Switch sw = new Switch(c);
        sw.setVisibility(View.GONE);
        try {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{}
            };
            sw.setThumbTintList(new ColorStateList(states, new int[]{0xFFFFFFFF, 0xFF6D8497}));
            sw.setTrackTintList(new ColorStateList(states, new int[]{C_ACC, 0xFF26323F}));
        } catch (Throwable ignored) {
        }
        root.addView(sw);

        TextView btn = tv(c, "", 12, C_ACC, false);
        btn.setPadding(dp(c, 10), dp(c, 5), dp(c, 10), dp(c, 5));
        btn.setBackground(round(C_CARD2, dp(c, 9)));
        btn.setVisibility(View.GONE);
        root.addView(btn);

        r.root = root;
        r.emoji = emoji;
        r.icon = icon;
        r.title = title;
        r.sub = sub;
        r.sw = sw;
        r.btn = btn;
        return r;
    }

    /** 行重置到只显示图标 + 文案的默认状态。 */
    public static void resetRow(Row r) {
        Context c = r.root.getContext();
        r.root.setBackground(round(C_CARD, dp(c, 14)));
        r.root.setOnClickListener(null);
        r.emoji.setVisibility(View.GONE);
        r.icon.setVisibility(View.GONE);
        r.icon.setImageDrawable(null);
        r.title.setTextColor(C_TEXT);
        r.sub.setTextColor(C_SUB);
        r.sub.setVisibility(View.VISIBLE);
        r.sw.setVisibility(View.GONE);
        r.sw.setOnCheckedChangeListener(null);
        r.btn.setVisibility(View.GONE);
        r.btn.setOnClickListener(null);
    }
}
