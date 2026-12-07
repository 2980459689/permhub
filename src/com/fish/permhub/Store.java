package com.fish.permhub;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * 权限数据：一次 dumpsys package + awk 提取所有第三方应用的运行时权限状态，
 * 应用名/图标走本机 PackageManager，不上报、不联网。
 */
public final class Store {

    public static final class AppEntry {
        public final String pkg;
        public String label;
        public boolean system;
        /** 运行时权限 -> 是否授予（只包含应用申请过的） */
        public final HashMap<String, Boolean> perms = new HashMap<>();

        AppEntry(String pkg) {
            this.pkg = pkg;
        }

        public boolean granted(String perm) {
            Boolean b = perms.get(perm);
            return b != null && b;
        }

        public int onGroups() {
            int n = 0;
            for (PermDefs.Group g : PermDefs.RUNTIME) {
                if (PermDefs.groupOn(this, g)) n++;
            }
            return n;
        }
    }

    public static final ArrayList<AppEntry> APPS = new ArrayList<>();
    public static final HashMap<String, AppEntry> BY_PKG = new HashMap<>();
    /** key = pkg + "#" + op，value = appops 模式 */
    public static final HashMap<String, String> OPS = new HashMap<>();

    public static long lastLoadAt = 0L;
    public static int lastRawLines = 0;

    private Store() {
    }

    // ---------------- 加载 ----------------

    public static String loadScript(boolean includeSystem) {
        String flag = includeSystem ? "" : "-3 ";
        return "LIST=$(pm list packages " + flag + "| sed 's/^package://' | tr '\\n' ' '); "
                + "dumpsys package | awk -v pkgs=\"$LIST\" '"
                + "BEGIN{n=split(pkgs,a,\" \");for(i=1;i<=n;i++)want[a[i]]=1} "
                + "/^[ \\t]*Package \\[/{p=$0;sub(/^[ \\t]*Package \\[/,\"\",p);sub(/\\].*/,\"\",p);"
                + "keep=(p in want);inrt=0;next} "
                + "keep&&/^[ \\t]*runtime permissions:/{inrt=1;next} "
                + "keep&&inrt&&/granted=/{u=$1;sub(/:.*/,\"\",u);g=$2;sub(/,.*/,\"\",g);print p\"|\"u\"|\"g;next} "
                + "keep&&inrt{inrt=0}'";
    }

    /** 兜底：整表 dump 解析不到时，逐个包读（慢，但兼容某些改过 dumpsys 输出的系统）。 */
    public static String loadScriptSlow(boolean includeSystem) {
        String flag = includeSystem ? "" : "-3 ";
        return "for p in $(pm list packages " + flag + "| sed 's/^package://'); do "
                + "dumpsys package \"$p\" 2>/dev/null | awk -v pkg=\"$p\" '"
                + "/^[ \\t]*runtime permissions:/{f=1;next} "
                + "f&&/granted=/{u=$1;sub(/:.*/,\"\",u);g=$2;sub(/,.*/,\"\",g);print pkg\"|\"u\"|\"g;next} "
                + "f{f=0}'; done";
    }

    /** 阻塞调用，必须在后台线程执行。 */
    public static void load(Context ctx, boolean includeSystem) {
        ArrayList<AppEntry> list = parse(Shell.run(loadScript(includeSystem), 90000).stdout);
        if (list.isEmpty()) {
            list = parse(Shell.run(loadScriptSlow(includeSystem), 240000).stdout);
        }

        PackageManager pm = ctx.getPackageManager();
        for (AppEntry e : list) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(e.pkg, 0);
                CharSequence lab = pm.getApplicationLabel(ai);
                e.label = lab == null ? e.pkg : lab.toString();
                e.system = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            } catch (Throwable t) {
                e.label = e.pkg;
            }
            if (e.label == null || e.label.length() == 0) e.label = e.pkg;
        }

        final Collator col = Collator.getInstance(Locale.CHINA);
        Collections.sort(list, new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry x, AppEntry y) {
                int c = col.compare(x.label, y.label);
                return c != 0 ? c : x.pkg.compareTo(y.pkg);
            }
        });

        HashMap<String, AppEntry> map = new HashMap<>();
        for (AppEntry e : list) map.put(e.pkg, e);

        synchronized (APPS) {
            APPS.clear();
            APPS.addAll(list);
            BY_PKG.clear();
            BY_PKG.putAll(map);
        }
        lastLoadAt = System.currentTimeMillis();
    }

    /** 解析 "pkg|perm|true" 行。 */
    public static ArrayList<AppEntry> parse(String raw) {
        ArrayList<AppEntry> list = new ArrayList<>();
        HashMap<String, AppEntry> map = new HashMap<>();
        lastRawLines = 0;
        if (raw == null) return list;
        String[] lines = raw.split("\n");
        for (String line : lines) {
            if (line.length() == 0) continue;
            int a = line.indexOf('|');
            if (a <= 0) continue;
            int b = line.indexOf('|', a + 1);
            if (b <= a) continue;
            String pkg = line.substring(0, a).trim();
            String perm = line.substring(a + 1, b).trim();
            String gr = line.substring(b + 1).trim();
            if (pkg.length() == 0 || perm.length() == 0) continue;
            if (pkg.equals("com.fish.permhub")) continue;
            AppEntry e = map.get(pkg);
            if (e == null) {
                e = new AppEntry(pkg);
                map.put(pkg, e);
                list.add(e);
            }
            e.perms.put(perm, gr.contains("=true") || gr.equals("true"));
            lastRawLines++;
        }
        return list;
    }

    public static List<AppEntry> snapshot() {
        synchronized (APPS) {
            return new ArrayList<>(APPS);
        }
    }

    public static AppEntry find(String pkg) {
        synchronized (APPS) {
            return BY_PKG.get(pkg);
        }
    }

    // ---------------- 统计 ----------------

    public static int requestedCount(PermDefs.Group g) {
        int n = 0;
        for (AppEntry e : snapshot()) {
            if (PermDefs.groupRequested(e, g)) n++;
        }
        return n;
    }

    public static int grantedCount(PermDefs.Group g) {
        int n = 0;
        for (AppEntry e : snapshot()) {
            if (PermDefs.groupRequested(e, g) && PermDefs.groupOn(e, g)) n++;
        }
        return n;
    }

    public static ArrayList<AppEntry> appsForGroup(PermDefs.Group g) {
        ArrayList<AppEntry> out = new ArrayList<>();
        for (AppEntry e : snapshot()) {
            if (PermDefs.groupRequested(e, g)) out.add(e);
        }
        return out;
    }

    /** 只重读一个包的运行时权限状态，用于单次开关后校正 UI。阻塞调用。 */
    public static void refreshOne(String pkg) {
        AppEntry e = find(pkg);
        if (e == null) return;
        String script = "dumpsys package " + pkg + " 2>/dev/null | awk '"
                + "/^[ \\t]*runtime permissions:/{f=1;next} "
                + "f&&/granted=/{u=$1;sub(/:.*/,\"\",u);g=$2;sub(/,.*/,\"\",g);print u\"|\"g;next} "
                + "f{f=0}'";
        Shell.Out o = Shell.run(script, 25000);
        HashMap<String, Boolean> m = new HashMap<>();
        for (String line : (o.stdout == null ? "" : o.stdout).split("\n")) {
            int i = line.indexOf('|');
            if (i <= 0) continue;
            String perm = line.substring(0, i).trim();
            String val = line.substring(i + 1).trim();
            if (perm.length() == 0) continue;
            m.put(perm, val.contains("=true") || val.equals("true"));
        }
        if (!m.isEmpty()) {
            e.perms.clear();
            e.perms.putAll(m);
        }
    }

    // ---------------- 写命令 ----------------

    public static String cmdSet(PermDefs.Group g, String pkg, boolean on) {
        StringBuilder sb = new StringBuilder();
        if (g.ops != null) {
            for (String op : g.ops) {
                sb.append("cmd appops set --uid ").append(pkg).append(' ').append(op)
                        .append(on ? " allow" : " ignore").append(" 2>&1; ");
            }
        }
        if (g.perms != null) {
            String[] seq = g.perms;
            if (!on) {
                seq = new String[g.perms.length];
                for (int i = 0; i < g.perms.length; i++) {
                    seq[i] = g.perms[g.perms.length - 1 - i];
                }
            }
            for (String p : seq) {
                sb.append(on ? "pm grant --user 0 " : "pm revoke --user 0 ")
                        .append(pkg).append(' ').append(p).append(" 2>&1; ");
            }
        }
        return sb.toString();
    }

    /** 单个应用一次性关掉所有运行时权限组。 */
    public static String cmdAppAllOff(String pkg) {
        StringBuilder sb = new StringBuilder();
        for (PermDefs.Group g : PermDefs.RUNTIME) {
            sb.append(cmdSet(g, pkg, false));
        }
        return sb.toString();
    }

    // ---------------- appops 读写 ----------------

    public static String opsScript(String pkg) {
        return "cmd appops get " + pkg + " 2>&1";
    }

    /** 阻塞调用，必须在后台线程执行。 */
    public static void loadOps(String pkg) {
        Shell.Out o = Shell.run(opsScript(pkg), 20000);
        String raw = o.stdout == null ? "" : o.stdout;
        for (String line : raw.split("\n")) {
            String t = line.trim();
            if (t.length() == 0) continue;
            int c = t.indexOf(':');
            if (c <= 0) continue;
            String op = t.substring(0, c).trim();
            if (op.length() == 0 || op.indexOf(' ') >= 0) continue;
            boolean upper = true;
            for (int i = 0; i < op.length(); i++) {
                char ch = op.charAt(i);
                if (!((ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_')) {
                    upper = false;
                    break;
                }
            }
            if (!upper) continue;
            String v = t.substring(c + 1).trim();
            int sc = v.indexOf(';');
            if (sc >= 0) v = v.substring(0, sc).trim();
            OPS.put(pkg + "#" + op, v);
        }
    }

    /** null = 还没读到；true/false = 当前状态。 */
    public static Boolean opState(String pkg, String op) {
        String v = OPS.get(pkg + "#" + op);
        if (v == null) return null;
        if (v.equals("allow") || v.equals("foreground") || v.equals("allow-if-no-op")
                || v.equals("always") || v.equals("all")) {
            return Boolean.TRUE;
        }
        return Boolean.FALSE;
    }

    public static String opRaw(String pkg, String op) {
        return OPS.get(pkg + "#" + op);
    }
}
