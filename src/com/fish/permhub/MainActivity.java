package com.fish.permhub;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {

    private static final int PAGE_NOAUTH = 0;
    private static final int PAGE_PERMS = 1;
    private static final int PAGE_GROUP = 2;
    private static final int PAGE_APPS = 3;
    private static final int PAGE_DETAIL = 4;
    private static final int PAGE_BATCH = 5;

    private static final int ROW_ACTION_ALLOFF = -1;
    private static final String ROW_OPS_HEAD = "OPS_HEAD";

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout rootView;
    private FrameLayout body;
    private TextView badge;
    private TextView subtitle;
    private TextView tabPerms;
    private TextView tabApps;
    private TextView tabBatch;

    private View busyView;
    private TextView busyText;
    private boolean busy;
    private String busyMsg = "";

    private int page = PAGE_NOAUTH;
    private PermDefs.Group curGroup;
    private Store.AppEntry curApp;
    private boolean includeSystem;
    private RowAdapter adapter;

    private SharedPreferences prefs;
    private boolean detected;

    // ---------------- 生命周期 ----------------

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("cfg", MODE_PRIVATE);
        includeSystem = prefs.getBoolean("include_system", false);

        getWindow().setStatusBarColor(UiKit.C_BG);
        getWindow().setNavigationBarColor(UiKit.C_BG);

        buildShell();
        installShizukuHooks();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Shell.mode == Shell.NONE) detectMode(true);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (page == PAGE_GROUP) {
            page = PAGE_PERMS;
            render();
            return;
        }
        if (page == PAGE_DETAIL) {
            page = PAGE_APPS;
            render();
            return;
        }
        super.onBackPressed();
    }

    // ---------------- 外壳 ----------------

    private void buildShell() {
        rootView = new LinearLayout(this);
        rootView.setOrientation(LinearLayout.VERTICAL);
        rootView.setBackgroundColor(UiKit.C_BG);
        rootView.setFitsSystemWindows(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(14), dp(14), dp(4));

        TextView title = UiKit.tv(this, "权限总管", 19, UiKit.C_TEXT, true);
        top.addView(title);
        top.addView(UiKit.spacer(this));

        badge = UiKit.tv(this, "检测中", 11, UiKit.C_SUB, false);
        badge.setPadding(dp(10), dp(5), dp(10), dp(5));
        badge.setBackground(UiKit.round(UiKit.C_CARD2, dp(10)));
        badge.setOnClickListener(v -> showModeDialog());
        top.addView(badge);

        rootView.addView(top);

        subtitle = UiKit.tv(this, "", 12, UiKit.C_SUB, false);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitle.setPadding(dp(16), 0, dp(16), dp(10));
        rootView.addView(subtitle);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(14), 0, dp(14), dp(8));

        tabPerms = makeTab("按权限");
        tabApps = makeTab("按应用");
        tabBatch = makeTab("批量");
        tabs.addView(tabPerms);
        tabs.addView(tabApps);
        tabs.addView(tabBatch);
        rootView.addView(tabs);

        body = new FrameLayout(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        body.setLayoutParams(blp);
        rootView.addView(body);

        setContentView(rootView);
    }

    private TextView makeTab(String s) {
        TextView t = UiKit.tv(this, s, 13, UiKit.C_SUB, false);
        t.setPadding(dp(14), dp(7), dp(14), dp(7));
        t.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(v -> {
            if (busy) return;
            if (Shell.mode == Shell.NONE) {
                page = PAGE_NOAUTH;
                render();
                return;
            }
            if (t == tabPerms) {
                page = PAGE_PERMS;
            } else if (t == tabApps) {
                page = PAGE_APPS;
            } else {
                page = PAGE_BATCH;
            }
            render();
        });
        return t;
    }

    private void styleTabs() {
        boolean ok = Shell.mode != Shell.NONE;
        int active = -1;
        if (page == PAGE_PERMS || page == PAGE_GROUP) active = 0;
        else if (page == PAGE_APPS || page == PAGE_DETAIL) active = 1;
        else if (page == PAGE_BATCH) active = 2;

        TextView[] all = {tabPerms, tabApps, tabBatch};
        for (int i = 0; i < all.length; i++) {
            TextView t = all[i];
            if (!ok) {
                t.setTextColor(UiKit.C_SUB);
                t.setBackgroundColor(Color.TRANSPARENT);
                continue;
            }
            if (i == active) {
                t.setTextColor(UiKit.C_ACC);
                t.setBackground(UiKit.round(0x1F2FD3C2, dp(10)));
            } else {
                t.setTextColor(UiKit.C_SUB);
                t.setBackgroundColor(Color.TRANSPARENT);
            }
        }
    }

    private void updateChrome() {
        if (Shell.mode == Shell.SHIZUKU) {
            int v = Shell.shizukuVersion();
            badge.setText(v > 0 ? "Shizuku v" + v : "Shizuku");
            badge.setTextColor(UiKit.C_ACC);
            badge.setBackground(UiKit.round(0x1F2FD3C2, dp(10)));
        } else if (Shell.mode == Shell.ROOT) {
            badge.setText("Root");
            badge.setTextColor(UiKit.C_ACC);
            badge.setBackground(UiKit.round(0x1F2FD3C2, dp(10)));
        } else if (Shell.shizukuConnected()) {
            badge.setText("待授权");
            badge.setTextColor(UiKit.C_WARN);
            badge.setBackground(UiKit.round(0x22F2A03D, dp(10)));
        } else {
            badge.setText("未连接");
            badge.setTextColor(UiKit.C_WARN);
            badge.setBackground(UiKit.round(0x22F2A03D, dp(10)));
        }

        if (page == PAGE_NOAUTH) {
            subtitle.setText("需要一次授权才能修改其他应用的权限");
        } else if (page == PAGE_PERMS) {
            subtitle.setText("点权限看应用 · 右侧「全关」一次收回该权限");
        } else if (page == PAGE_GROUP) {
            subtitle.setText(curGroup == null ? "" : curGroup.name + " · 开关立即生效");
        } else if (page == PAGE_APPS) {
            subtitle.setText("点应用查看它申请的全部敏感权限");
        } else if (page == PAGE_DETAIL) {
            subtitle.setText(curApp == null ? "" : curApp.label + " · " + curApp.pkg);
        } else {
            subtitle.setText("批量改动会立即生效，应用可能被系统重启");
        }
        styleTabs();
    }

    // ---------------- 环境检测 ----------------

    private void installShizukuHooks() {
        try {
            Shizuku.addRequestPermissionResultListener((requestCode, grantResult) -> ui.post(() -> {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    Shell.mode = Shell.SHIZUKU;
                    toast("Shizuku 已授权");
                    loadData();
                } else {
                    toast("Shizuku 授权被拒绝");
                    render();
                }
            }));
            Shizuku.addBinderReceivedListenerSticky(() -> ui.post(() -> {
                if (Shell.mode == Shell.NONE && Shell.shizukuGranted()) {
                    Shell.mode = Shell.SHIZUKU;
                    loadData();
                } else {
                    updateChrome();
                }
            }));
            Shizuku.addBinderDeadListener(() -> ui.post(() -> {
                if (Shell.mode == Shell.SHIZUKU) {
                    Shell.mode = Shell.NONE;
                    detected = false;
                    updateChrome();
                    render();
                }
            }));
        } catch (Throwable ignored) {
        }
    }

    private void detectMode(boolean force) {
        if (busy) return;
        busy(true, "检测执行权限…");
        worker.execute(() -> {
            int m = Shell.NONE;
            if (Shell.shizukuConnected() && Shell.shizukuGranted()) {
                m = Shell.SHIZUKU;
            } else if (Shell.shizukuConnected()) {
                // 已连接但未授权：请求一次
                m = Shell.NONE;
            } else if (Shell.suAvailable()) {
                m = Shell.ROOT;
            }
            final int fm = m;
            ui.post(() -> {
                detected = true;
                Shell.mode = fm;
                busy(false, "");
                if (fm == Shell.NONE && Shell.shizukuConnected()) {
                    try {
                        Shell.requestShizuku();
                    } catch (Throwable ignored) {
                    }
                }
                if (fm == Shell.NONE) {
                    page = PAGE_NOAUTH;
                    updateChrome();
                    render();
                } else {
                    loadData();
                }
            });
        });
    }

    private void loadData() {
        if (Shell.mode == Shell.NONE) {
            page = PAGE_NOAUTH;
            render();
            return;
        }
        busy(true, "读取应用与权限表…");
        final boolean sys = includeSystem;
        worker.execute(() -> {
            final long t0 = System.currentTimeMillis();
            Store.load(MainActivity.this, sys);
            final long cost = System.currentTimeMillis() - t0;
            ui.post(() -> {
                busy(false, "");
                if (isFinishing()) return;
                if (page == PAGE_NOAUTH) page = PAGE_PERMS;
                render();
                if (Store.APPS.isEmpty()) {
                    toast("没读到权限数据（" + Math.round(cost / 1000.0) + "s），点右上角重试");
                }
            });
        });
    }

    // ---------------- 渲染 ----------------

    private void render() {
        if (body == null) return;
        body.removeAllViews();
        adapter = null;
        View content;
        switch (page) {
            case PAGE_PERMS:
                content = buildPermsPage();
                break;
            case PAGE_GROUP:
                content = buildGroupPage();
                break;
            case PAGE_APPS:
                content = buildAppsPage();
                break;
            case PAGE_DETAIL:
                content = buildDetailPage();
                break;
            case PAGE_BATCH:
                content = buildBatchPage();
                break;
            default:
                content = buildNoAuthPage();
                break;
        }
        body.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        updateChrome();
        if (busy) busy(true, busyMsg);
    }

    private View emptyView(String title, String desc) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(22), dp(40), dp(22), dp(20));

        TextView t = UiKit.tv(this, title, 15, UiKit.C_TEXT, true);
        t.setGravity(Gravity.CENTER);
        col.addView(t);

        TextView d = UiKit.tv(this, desc, 12, UiKit.C_SUB, false);
        d.setGravity(Gravity.CENTER);
        d.setPadding(0, dp(10), 0, 0);
        d.setLineSpacing(dp(3), 1f);
        col.addView(d);

        TextView btn = UiKit.tv(this, "重新读取", 13, 0xFF06202A, true);
        btn.setGravity(Gravity.CENTER);
        btn.setPadding(0, dp(11), 0, dp(11));
        btn.setBackground(UiKit.round(UiKit.C_ACC, dp(12)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(v -> loadData());
        col.addView(btn);

        return col;
    }

    private ListView newList() {
        ListView lv = new ListView(this);
        lv.setBackgroundColor(UiKit.C_BG);
        lv.setDivider(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(dp(8));
        lv.setPadding(dp(12), dp(6), dp(12), dp(24));
        lv.setClipToPadding(false);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        lv.setCacheColorHint(Color.TRANSPARENT);
        return lv;
    }

    private abstract class RowAdapter extends BaseAdapter {
        abstract int count();

        abstract void bind(UiKit.Row r, int i);

        @Override
        public int getCount() {
            return count();
        }

        @Override
        public Object getItem(int i) {
            return i;
        }

        @Override
        public long getItemId(int i) {
            return i;
        }

        @Override
        public View getView(int i, View cv, ViewGroup parent) {
            UiKit.Row r;
            if (cv == null) {
                r = UiKit.makeRow(MainActivity.this);
                cv = r.root;
                cv.setTag(r);
            } else {
                r = (UiKit.Row) cv.getTag();
            }
            UiKit.resetRow(r);
            bind(r, i);
            return cv;
        }
    }

    // ---------------- 页面：按权限 ----------------

    private View buildPermsPage() {
        if (Store.APPS.isEmpty()) {
            return emptyView("没读到权限数据",
                    "执行端能启动，但 dumpsys package 里没解析出内容。点右上角「重新读取权限表」，或换 Shizuku / Root 再试。");
        }
        ListView lv = newList();
        adapter = new RowAdapter() {
            @Override
            int count() {
                return PermDefs.RUNTIME.length;
            }

            @Override
            void bind(UiKit.Row r, int i) {
                final PermDefs.Group g = PermDefs.RUNTIME[i];
                r.emoji.setVisibility(View.VISIBLE);
                r.emoji.setText(g.emoji);
                r.title.setText(g.name);

                final int on = Store.grantedCount(g);
                final int req = Store.requestedCount(g);
                r.sub.setText(on + " / " + req + " 个应用已授权");

                boolean hasOn = on > 0;
                r.btn.setVisibility(View.VISIBLE);
                r.btn.setText(hasOn ? "全关" : "无授权");
                r.btn.setTextColor(hasOn ? UiKit.C_DANGER : UiKit.C_SUB);
                if (hasOn) {
                    r.btn.setOnClickListener(v -> confirmBulkOffGroup(g));
                } else {
                    r.btn.setOnClickListener(null);
                }
                r.root.setOnClickListener(v -> openGroup(g));
            }
        };
        lv.setAdapter(adapter);
        return lv;
    }

    private void openGroup(PermDefs.Group g) {
        curGroup = g;
        page = PAGE_GROUP;
        render();
    }

    // ---------------- 页面：某权限下的应用 ----------------

    private View buildGroupPage() {
        ListView lv = newList();
        final ArrayList<Store.AppEntry> apps = curGroup == null
                ? new ArrayList<>() : Store.appsForGroup(curGroup);

        adapter = new RowAdapter() {
            @Override
            int count() {
                return apps.size();
            }

            @Override
            void bind(UiKit.Row r, int i) {
                final Store.AppEntry e = apps.get(i);
                r.icon.setVisibility(View.VISIBLE);
                try {
                    r.icon.setImageDrawable(getPackageManager().getApplicationIcon(e.pkg));
                } catch (Throwable ignored) {
                }
                r.title.setText(e.label);
                boolean on = PermDefs.groupOn(e, curGroup);
                r.sub.setText(on ? "已授权 · 点击或拨动开关收回" : "未授权");

                r.sw.setVisibility(View.VISIBLE);
                r.sw.setOnCheckedChangeListener(null);
                r.sw.setChecked(on);
                r.sw.setOnCheckedChangeListener((b, checked) -> applyGroup(curGroup, e, checked));
                r.root.setOnClickListener(v -> {
                    r.sw.setChecked(!r.sw.isChecked());
                });
                r.root.setOnLongClickListener(v -> {
                    openAppInfo(e.pkg);
                    return true;
                });
            }
        };
        lv.setAdapter(adapter);
        return lv;
    }

    private void applyGroup(final PermDefs.Group g, final Store.AppEntry e, final boolean on) {
        if (g == null || e == null) return;
        if (busy) {
            toast("上一个操作还没完成");
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        busy(true, (on ? "授予 " : "收回 ") + e.label + " · " + g.name);
        worker.execute(() -> {
            final Shell.Out o = Shell.run(Store.cmdSet(g, e.pkg, on), 40000);
            Store.refreshOne(e.pkg);
            ui.post(() -> {
                busy(false, "");
                if (isFinishing()) return;
                if (page == PAGE_PERMS) {
                    render();
                } else if (adapter != null) {
                    adapter.notifyDataSetChanged();
                } else {
                    render();
                }
                String err = o.errNoise();
                if (looksError(err)) toast(shorten(err));
            });
        });
    }

    // ---------------- 页面：按应用 ----------------

    private View buildAppsPage() {
        ListView lv = newList();
        final List<Store.AppEntry> apps = Store.snapshot();

        adapter = new RowAdapter() {
            @Override
            int count() {
                return apps.size();
            }

            @Override
            void bind(UiKit.Row r, int i) {
                final Store.AppEntry e = apps.get(i);
                r.icon.setVisibility(View.VISIBLE);
                try {
                    r.icon.setImageDrawable(getPackageManager().getApplicationIcon(e.pkg));
                } catch (Throwable ignored) {
                }
                r.title.setText(e.label);
                int on = e.onGroups();
                if (on > 0) {
                    r.sub.setText(on + " 项敏感权限已开启");
                    r.sub.setTextColor(UiKit.C_WARN);
                } else {
                    r.sub.setText("没有已开启的敏感权限");
                    r.sub.setTextColor(UiKit.C_SUB);
                }
                r.root.setOnClickListener(v -> openDetail(e));
                r.root.setOnLongClickListener(v -> {
                    openAppInfo(e.pkg);
                    return true;
                });
            }
        };
        lv.setAdapter(adapter);
        return lv;
    }

    private void openDetail(Store.AppEntry e) {
        curApp = e;
        page = PAGE_DETAIL;
        render();
        final String pkg = e.pkg;
        worker.execute(() -> {
            Store.loadOps(pkg);
            ui.post(() -> {
                if (isFinishing()) return;
                if (page == PAGE_DETAIL && curApp != null && curApp.pkg.equals(pkg) && adapter != null) {
                    adapter.notifyDataSetChanged();
                }
            });
        });
    }

    // ---------------- 页面：应用详情 ----------------

    private View buildDetailPage() {
        final Store.AppEntry e = curApp;
        ListView lv = newList();
        if (e == null) return lv;

        final ArrayList<Object> rows = new ArrayList<>();
        rows.add(Integer.valueOf(ROW_ACTION_ALLOFF));
        for (PermDefs.Group g : PermDefs.RUNTIME) {
            if (PermDefs.groupRequested(e, g)) rows.add(g);
        }
        rows.add(ROW_OPS_HEAD);
        for (PermDefs.Group g : PermDefs.OPS) rows.add(g);

        adapter = new RowAdapter() {
            @Override
            int count() {
                return rows.size();
            }

            @Override
            void bind(UiKit.Row r, int i) {
                Object o = rows.get(i);

                if (o instanceof Integer) {
                    r.title.setText("关闭此应用的全部敏感权限");
                    r.title.setTextColor(UiKit.C_DANGER);
                    r.sub.setText("逐项 revoke 下面的运行时权限");
                    r.btn.setVisibility(View.VISIBLE);
                    r.btn.setText("执行");
                    r.btn.setTextColor(UiKit.C_DANGER);
                    r.btn.setOnClickListener(v -> confirmAppAllOff(e));
                    return;
                }

                if (ROW_OPS_HEAD.equals(o)) {
                    r.root.setBackground(UiKit.round(Color.TRANSPARENT, dp(2)));
                    r.title.setText("特殊权限 / 后台行为（appops）");
                    r.title.setTextColor(UiKit.C_SUB);
                    r.sub.setVisibility(View.GONE);
                    return;
                }

                final PermDefs.Group g = (PermDefs.Group) o;
                r.emoji.setVisibility(View.VISIBLE);
                r.emoji.setText(g.emoji);
                r.title.setText(g.name);

                if (!g.isOps()) {
                    boolean on = PermDefs.groupOn(e, g);
                    r.sub.setText(on ? "已授权" : "未授权");
                    r.sw.setVisibility(View.VISIBLE);
                    r.sw.setOnCheckedChangeListener(null);
                    r.sw.setChecked(on);
                    r.sw.setOnCheckedChangeListener((b, checked) -> applyGroup(g, e, checked));
                    return;
                }

                Boolean st = Store.opState(e.pkg, g.primary);
                String raw = Store.opRaw(e.pkg, g.primary);
                r.sw.setVisibility(View.VISIBLE);
                r.sw.setOnCheckedChangeListener(null);
                if (st == null) {
                    r.sw.setChecked(false);
                    r.sub.setText(raw == null ? "系统未记录 · 可强制设置" : raw);
                } else {
                    r.sw.setChecked(st);
                    r.sub.setText(st ? "允许" : "已限制（" + (raw == null ? "ignore" : raw) + "）");
                }
                r.sw.setOnCheckedChangeListener((b, checked) -> applyOp(g, e, checked));
            }
        };
        lv.setAdapter(adapter);
        return lv;
    }

    private void applyOp(final PermDefs.Group g, final Store.AppEntry e, final boolean on) {
        if (g == null || g.ops == null) return;
        if (busy) {
            toast("上一个操作还没完成");
            if (adapter != null) adapter.notifyDataSetChanged();
            return;
        }
        busy(true, (on ? "允许 " : "限制 ") + e.label + " · " + g.name);
        worker.execute(() -> {
            final Shell.Out o = Shell.run(Store.cmdSet(g, e.pkg, on), 30000);
            for (String op : g.ops) {
                Store.OPS.put(e.pkg + "#" + op, on ? "allow" : "ignore");
            }
            ui.post(() -> {
                busy(false, "");
                if (isFinishing()) return;
                if (adapter != null) adapter.notifyDataSetChanged();
                else render();
                String err = o.errNoise();
                if (looksError(err)) toast(shorten(err));
            });
        });
    }

    private void confirmAppAllOff(final Store.AppEntry e) {
        new AlertDialog.Builder(this)
                .setTitle("关闭 " + e.label + " 的全部敏感权限？")
                .setMessage("相机、麦克风、位置、通讯录等所有已开启的运行时权限都会被收回，应用会被系统重启。")
                .setNegativeButton("取消", null)
                .setPositiveButton("全部关闭", (d, w) -> {
                    busy = true;
                    busyMsg = "正在关闭 " + e.label + " 的权限…";
                    busy(true, busyMsg);
                    worker.execute(() -> {
                        final Shell.Out o = Shell.run(Store.cmdAppAllOff(e.pkg), 60000);
                        Store.refreshOne(e.pkg);
                        ui.post(() -> {
                            busy(false, "");
                            if (isFinishing()) return;
                            render();
                            toast(looksError(o.errNoise()) ? shorten(o.errNoise()) : "已关闭");
                        });
                    });
                })
                .show();
    }

    // ---------------- 页面：批量 ----------------

    private View buildBatchPage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(UiKit.C_BG);
        sv.setPadding(dp(12), dp(6), dp(12), dp(24));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);

        LinearLayout tip = new LinearLayout(this);
        tip.setOrientation(LinearLayout.VERTICAL);
        tip.setBackground(UiKit.round(UiKit.C_CARD, dp(14)));
        tip.setPadding(dp(14), dp(12), dp(14), dp(12));
        TextView t1 = UiKit.tv(this, "批量操作", 14, UiKit.C_TEXT, true);
        TextView t2 = UiKit.tv(this, "点「全关」会把该权限下所有应用一次性收回；改完应用进程会被系统结束，属正常现象。",
                11.5f, UiKit.C_SUB, false);
        t2.setPadding(0, dp(4), 0, 0);
        tip.addView(t1);
        tip.addView(t2);
        col.addView(tip);
        col.addView(UiKit.gap(this, 10));

        TextView bigBtn = UiKit.tv(this, "关闭全部应用的敏感权限", 14, UiKit.C_DANGER, true);
        bigBtn.setGravity(Gravity.CENTER);
        bigBtn.setPadding(0, dp(14), 0, dp(14));
        bigBtn.setBackground(UiKit.round(0x1AFF6B6B, dp(14), 0x40FF6B6B, dp(1)));
        bigBtn.setOnClickListener(v -> confirmAllOff());
        col.addView(bigBtn);
        col.addView(UiKit.gap(this, 12));

        for (final PermDefs.Group g : PermDefs.RUNTIME) {
            final int on = Store.grantedCount(g);
            final int req = Store.requestedCount(g);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(UiKit.round(UiKit.C_CARD, dp(14)));
            row.setPadding(dp(12), dp(10), dp(8), dp(10));

            TextView em = UiKit.tv(this, g.emoji, 18, UiKit.C_TEXT, false);
            em.setGravity(Gravity.CENTER);
            em.setLayoutParams(new LinearLayout.LayoutParams(dp(28), dp(28)));
            row.addView(em);

            LinearLayout mid = new LinearLayout(this);
            mid.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            mlp.leftMargin = dp(10);
            mid.setLayoutParams(mlp);
            mid.addView(UiKit.tv(this, g.name, 14, UiKit.C_TEXT, false));
            TextView sub = UiKit.tv(this, on + " / " + req + " 个应用已授权", 11.5f, UiKit.C_SUB, false);
            sub.setPadding(0, dp(3), 0, 0);
            mid.addView(sub);
            row.addView(mid);

            TextView btn = UiKit.tv(this, on > 0 ? "全关" : "无授权", 12,
                    on > 0 ? UiKit.C_DANGER : UiKit.C_SUB, false);
            btn.setPadding(dp(10), dp(5), dp(10), dp(5));
            btn.setBackground(UiKit.round(UiKit.C_CARD2, dp(9)));
            if (on > 0) btn.setOnClickListener(v -> confirmBulkOffGroup(g));
            row.addView(btn);

            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setPadding(0, 0, 0, dp(8));
            wrap.addView(row);
            col.addView(wrap);
        }

        col.addView(UiKit.gap(this, 6));

        LinearLayout sysRow = new LinearLayout(this);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.setGravity(Gravity.CENTER_VERTICAL);
        sysRow.setBackground(UiKit.round(UiKit.C_CARD, dp(14)));
        sysRow.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout mid2 = new LinearLayout(this);
        mid2.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        mid2.setLayoutParams(m2);
        mid2.addView(UiKit.tv(this, "包含系统应用", 14, UiKit.C_TEXT, false));
        TextView s2 = UiKit.tv(this, "默认只列第三方应用；打开后会重新读取", 11.5f, UiKit.C_SUB, false);
        s2.setPadding(0, dp(3), 0, 0);
        mid2.addView(s2);
        sysRow.addView(mid2);

        Switch sw = new Switch(this);
        sw.setChecked(includeSystem);
        try {
            int[][] states = new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}};
            sw.setThumbTintList(new android.content.res.ColorStateList(states, new int[]{0xFFFFFFFF, 0xFF6D8497}));
            sw.setTrackTintList(new android.content.res.ColorStateList(states, new int[]{UiKit.C_ACC, 0xFF26323F}));
        } catch (Throwable ignored) {
        }
        sw.setOnCheckedChangeListener((b, checked) -> {
            includeSystem = checked;
            prefs.edit().putBoolean("include_system", checked).apply();
            loadData();
        });
        sysRow.addView(sw);
        col.addView(sysRow);

        TextView ver = UiKit.tv(this, "权限总管 1.0 · Shizuku / Root 双后端 · 不上传任何数据", 10.5f, 0xFF4E6275, false);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(16), 0, 0);
        col.addView(ver);

        return sv;
    }

    private void confirmBulkOffGroup(final PermDefs.Group g) {
        final int n = Store.grantedCount(g);
        if (n <= 0) {
            toast("这个权限当前没有已授权的应用");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("关闭全部「" + g.name + "」授权？")
                .setMessage("将对 " + n + " 个应用执行 revoke，应用会被系统重启。")
                .setNegativeButton("取消", null)
                .setPositiveButton("全部关闭", (d, w) -> runBulkGroupOff(g))
                .show();
    }

    private void runBulkGroupOff(final PermDefs.Group g) {
        final ArrayList<Store.AppEntry> targets = new ArrayList<>();
        for (Store.AppEntry e : Store.snapshot()) {
            if (PermDefs.groupOn(e, g)) targets.add(e);
        }
        if (targets.isEmpty()) return;
        busy(true, "正在关闭 " + targets.size() + " 个应用的「" + g.name + "」…");
        worker.execute(() -> {
            StringBuilder sb = new StringBuilder();
            for (Store.AppEntry e : targets) sb.append(Store.cmdSet(g, e.pkg, false));
            final Shell.Out o = Shell.run(sb.toString(), 120000);
            for (Store.AppEntry e : targets) Store.refreshOne(e.pkg);
            ui.post(() -> {
                busy(false, "");
                if (isFinishing()) return;
                render();
                toast("已处理 " + targets.size() + " 个应用");
                if (looksError(o.errNoise())) toast(shorten(o.errNoise()));
            });
        });
    }

    private void confirmAllOff() {
        new AlertDialog.Builder(this)
                .setTitle("关闭全部敏感权限？")
                .setMessage("会遍历所有应用，把所有已开启的运行时权限逐个收回。手机可能出现一阵卡顿，应用会被系统重启。")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认关闭", (d, w) -> runAllOff())
                .show();
    }

    private void runAllOff() {
        busy(true, "正在关闭全部敏感权限…");
        worker.execute(() -> {
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (PermDefs.Group g : PermDefs.RUNTIME) {
                for (Store.AppEntry e : Store.snapshot()) {
                    if (PermDefs.groupOn(e, g)) {
                        sb.append(Store.cmdSet(g, e.pkg, false));
                        n++;
                    }
                }
            }
            final int total = n;
            final Shell.Out o = Shell.run(sb.toString(), 180000);
            Store.load(MainActivity.this, includeSystem);
            ui.post(() -> {
                busy(false, "");
                if (isFinishing()) return;
                render();
                toast("已收回 " + total + " 组权限");
                if (looksError(o.errNoise())) toast(shorten(o.errNoise()));
            });
        });
    }

    // ---------------- 页面：未授权 ----------------

    private View buildNoAuthPage() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(UiKit.C_BG);
        sv.setPadding(dp(14), dp(8), dp(14), dp(24));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        sv.addView(col);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.round(UiKit.C_CARD, dp(16)));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));

        card.addView(UiKit.tv(this, "还差一步：执行权限", 16, UiKit.C_TEXT, true));

        TextView d1 = UiKit.tv(this, "改别的应用的权限需要 adb 级身份，App 自己做不到。两条路，任选其一：",
                12, UiKit.C_SUB, false);
        d1.setPadding(0, dp(8), 0, 0);
        card.addView(d1);

        TextView s1 = UiKit.tv(this,
                "① Shizuku（推荐，免 Root）\n装 Shizuku → 用无线调试或电脑 adb 启动它 → 回到这里点「授权 Shizuku」。",
                12, UiKit.C_TEXT, false);
        s1.setPadding(0, dp(12), 0, 0);
        s1.setLineSpacing(dp(3), 1f);
        card.addView(s1);

        TextView s2 = UiKit.tv(this,
                "② Root\n已有 Magisk / KernelSU 的话直接点「检测 Root」。",
                12, UiKit.C_TEXT, false);
        s2.setPadding(0, dp(10), 0, 0);
        s2.setLineSpacing(dp(3), 1f);
        card.addView(s2);

        TextView btnA = UiKit.tv(this, "授权 Shizuku", 14, 0xFF06202A, true);
        btnA.setGravity(Gravity.CENTER);
        btnA.setPadding(0, dp(13), 0, dp(13));
        btnA.setBackground(UiKit.round(UiKit.C_ACC, dp(12)));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        a.topMargin = dp(16);
        btnA.setLayoutParams(a);
        btnA.setOnClickListener(v -> {
            if (!Shell.shizukuInstalled(this)) {
                toast("没装 Shizuku，先去装一个");
                openShizukuPage();
                return;
            }
            if (!Shell.shizukuConnected()) {
                toast("Shizuku 还没启动，先在 Shizuku 里启动服务");
                openShizukuPage();
                return;
            }
            Shell.requestShizuku();
        });
        card.addView(btnA);

        TextView btnB = UiKit.tv(this, "检测 Root / 重新检测", 13, UiKit.C_TEXT, false);
        btnB.setGravity(Gravity.CENTER);
        btnB.setPadding(0, dp(11), 0, dp(11));
        btnB.setBackground(UiKit.round(UiKit.C_CARD2, dp(12)));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(8);
        btnB.setLayoutParams(bp);
        btnB.setOnClickListener(v -> {
            detected = false;
            detectMode(true);
        });
        card.addView(btnB);

        TextView btnC = UiKit.tv(this, "去装 Shizuku / 打开 Shizuku", 12, UiKit.C_SUB, false);
        btnC.setGravity(Gravity.CENTER);
        btnC.setPadding(0, dp(12), 0, 0);
        btnC.setOnClickListener(v -> openShizukuPage());
        card.addView(btnC);

        col.addView(card);

        TextView note = UiKit.tv(this,
                "工作方式：通过 Shizuku（adb 身份）或 su 执行 pm grant / pm revoke 与 cmd appops，"
                        + "与你在电脑上用 adb 改权限是同一套接口。所有数据只在本机读取，不联网。",
                11, 0xFF5C7286, false);
        note.setPadding(dp(4), dp(16), dp(4), 0);
        note.setLineSpacing(dp(3), 1f);
        col.addView(note);

        return sv;
    }

    private void openShizukuPage() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=moe.shizuku.privileged.api"));
            startActivity(i);
        } catch (Throwable t) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://shizuku.rikka.app/download/")));
            } catch (Throwable ignored) {
            }
        }
    }

    private void openAppInfo(String pkg) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + pkg));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 杂项 ----------------

    private void showModeDialog() {
        final String[] items = new String[]{
                "重新检测（Shizuku / Root）",
                "重新读取权限表",
                "用 Shizuku 授权",
                "打开 Shizuku"
        };
        new AlertDialog.Builder(this)
                .setTitle("执行后端")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        detected = false;
                        detectMode(true);
                    } else if (which == 1) {
                        loadData();
                    } else if (which == 2) {
                        if (Shell.shizukuConnected()) Shell.requestShizuku();
                        else toast("Shizuku 未启动");
                    } else {
                        openShizukuPage();
                    }
                })
                .show();
    }

    private void busy(boolean on, String msg) {
        busy = on;
        if (on) {
            busyMsg = msg;
            if (busyView == null) {
                FrameLayout fl = new FrameLayout(this);
                fl.setBackgroundColor(0xB80A1017);
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(Gravity.CENTER);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                blp.gravity = Gravity.CENTER;
                box.setLayoutParams(blp);
                busyText = UiKit.tv(this, "", 13, UiKit.C_TEXT, false);
                busyText.setGravity(Gravity.CENTER);
                busyText.setPadding(dp(18), dp(12), dp(18), dp(12));
                busyText.setBackground(UiKit.round(UiKit.C_CARD2, dp(14), 0x332FD3C2, dp(1)));
                box.addView(busyText);
                fl.addView(box);
                busyView = fl;
            }
            busyText.setText(msg);
            if (busyView.getParent() == null && body != null) {
                body.addView(busyView, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            }
        } else {
            if (busyView != null && busyView.getParent() != null) {
                ((ViewGroup) busyView.getParent()).removeView(busyView);
            }
        }
    }

    private int dp(float v) {
        return UiKit.dp(this, v);
    }

    private void toast(String s) {
        if (s == null) return;
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private static boolean looksError(String s) {
        if (s == null) return false;
        return s.contains("Error") || s.contains("Exception") || s.contains("error:")
                || s.contains("Failure") || s.contains("Unknown");
    }

    private static String shorten(String s) {
        if (s == null) return "";
        s = s.trim().replace('\n', ' ');
        return s.length() > 110 ? s.substring(0, 110) + "…" : s;
    }
}
