package com.fish.permhub;

import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * 执行层：优先 Shizuku（adb 权限），其次 Root。
 * 所有命令都通过 /system/bin/sh -c 执行，输出与退出码一并返回。
 */
public final class Shell {

    public static final int NONE = 0;
    public static final int SHIZUKU = 1;
    public static final int ROOT = 2;

    private static final ExecutorService POOL = Executors.newCachedThreadPool();

    private static String suBin;
    private static boolean suChecked;
    private static boolean shizukuInstalledCached;
    private static boolean shizukuInstalledKnown;

    /** 当前执行模式，由 MainActivity 在 UI 线程写、worker 读。 */
    public static volatile int mode = NONE;

    private Shell() {
    }

    public static final class Out {
        public int code;
        public String stdout = "";
        public String stderr = "";

        public boolean ok() {
            return code == 0;
        }

        public String all() {
            String s = stdout == null ? "" : stdout;
            String e = stderr == null ? "" : stderr;
            if (e.length() == 0) return s;
            return s + e;
        }

        public String errNoise() {
            if (stderr == null) return "";
            return stderr.trim();
        }
    }

    // ---------------- Shizuku ----------------

    public static boolean shizukuInstalled(android.content.Context ctx) {
        if (!shizukuInstalledKnown) {
            try {
                ctx.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
                shizukuInstalledCached = true;
            } catch (Throwable t) {
                shizukuInstalledCached = false;
            }
            shizukuInstalledKnown = true;
        }
        return shizukuInstalledCached;
    }

    public static boolean shizukuConnected() {
        try {
            return Shizuku.pingBinder();
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean shizukuGranted() {
        try {
            return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static int shizukuVersion() {
        try {
            return Shizuku.getVersion();
        } catch (Throwable t) {
            return -1;
        }
    }

    public static void requestShizuku() {
        try {
            Shizuku.requestPermission(1001);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- Root ----------------

    public static boolean suAvailable() {
        if (suChecked) return suBin != null;
        suChecked = true;
        String[] cands = {
                "su",
                "/system/bin/su",
                "/system/xbin/su",
                "/sbin/su",
                "/debug_ramdisk/su",
                "/data/adb/ksu/bin/su",
                "/data/adb/magisk/su"
        };
        for (String c : cands) {
            try {
                Process p = new ProcessBuilder(c, "-c", "id").redirectErrorStream(true).start();
                String s = readQuick(p, 2500);
                if (s != null && s.contains("uid=0")) {
                    suBin = c;
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static String readQuick(Process p, int timeoutMs) {
        try {
            InputStream in = p.getInputStream();
            final InputStream ref = in;
            Future<String> f = POOL.submit(() -> readAll(ref));
            boolean fin = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            if (!fin) {
                try {
                    p.destroy();
                } catch (Throwable ignored) {
                }
                return null;
            }
            return f.get(1, TimeUnit.SECONDS);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------------- 执行 ----------------

    public static Out run(String script) {
        return run(script, 30000);
    }

    public static Out run(String script, int timeoutMs) {
        Out o = new Out();
        Process p;
        try {
            int m = mode;
            if (m == ROOT) {
                p = new ProcessBuilder(suBin == null ? "su" : suBin, "-c", script).start();
            } else if (m == SHIZUKU) {
                p = Shizuku.newProcess(new String[]{"/system/bin/sh", "-c", script}, null, null);
            } else {
                o.code = -127;
                o.stderr = "没有执行权限";
                return o;
            }
        } catch (Throwable t) {
            o.code = -128;
            o.stderr = "启动失败：" + t;
            return o;
        }

        InputStream in = null;
        InputStream er = null;
        try {
            in = p.getInputStream();
            er = p.getErrorStream();
            final InputStream i1 = in;
            final InputStream i2 = er;
            Future<String> f1 = POOL.submit(() -> readAll(i1));
            Future<String> f2 = POOL.submit(() -> readAll(i2));

            boolean fin;
            try {
                fin = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (Throwable t) {
                fin = false;
            }
            if (!fin) {
                try {
                    p.destroy();
                } catch (Throwable ignored) {
                }
            }
            try {
                o.code = fin ? p.exitValue() : -1;
            } catch (Throwable t) {
                o.code = -1;
            }
            try {
                o.stdout = f1.get(5, TimeUnit.SECONDS);
            } catch (Throwable t) {
                o.stdout = "";
            }
            try {
                o.stderr = f2.get(5, TimeUnit.SECONDS);
            } catch (Throwable t) {
                o.stderr = "";
            }
            if (!fin && o.stderr.length() == 0) {
                o.stderr = "执行超时";
            }
        } catch (Throwable t) {
            o.code = -129;
            o.stderr = o.stderr + " " + t;
        } finally {
            close(in);
            close(er);
        }
        return o;
    }

    private static String readAll(InputStream s) {
        if (s == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream(16384);
        byte[] buf = new byte[8192];
        try {
            int n;
            while ((n = s.read(buf)) > 0) {
                bos.write(buf, 0, n);
                if (bos.size() > 48 * 1024 * 1024) break;
            }
        } catch (Throwable ignored) {
        }
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void close(InputStream s) {
        if (s != null) {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    public static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
