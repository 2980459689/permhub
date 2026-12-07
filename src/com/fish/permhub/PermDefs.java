package com.fish.permhub;

/**
 * 可统一管理的权限分组。
 * perms = 运行时权限（pm grant / pm revoke）
 * ops   = appops 名称（cmd appops set）
 */
public final class PermDefs {

    public static final String P = "android.permission.";

    public static final class Group {
        public final String id;
        public final String name;
        public final String emoji;
        /** 判断“开/关”的基准权限或 op */
        public final String primary;
        public final String[] perms;
        public final String[] ops;

        Group(String id, String name, String emoji, String primary, String[] perms, String[] ops) {
            this.id = id;
            this.name = name;
            this.emoji = emoji;
            this.primary = primary;
            this.perms = perms;
            this.ops = ops;
        }

        public boolean isOps() {
            return ops != null && ops.length > 0;
        }

        public String hint() {
            if (isOps()) return "appops";
            return perms.length == 1 ? "运行时权限" : "运行时权限 · " + perms.length + " 项";
        }
    }

    /** 运行时权限组，按界面上出现的顺序。 */
    public static final Group[] RUNTIME = {
            new Group("camera", "相机", "\uD83C\uDFA5", P + "CAMERA",
                    new String[]{P + "CAMERA"}, null),

            new Group("mic", "麦克风", "\uD83C\uDF99", P + "RECORD_AUDIO",
                    new String[]{P + "RECORD_AUDIO"}, null),

            new Group("location", "位置", "\uD83D\uDCCD", P + "ACCESS_FINE_LOCATION",
                    new String[]{P + "ACCESS_COARSE_LOCATION", P + "ACCESS_FINE_LOCATION"}, null),

            new Group("location_bg", "后台定位", "\uD83D\uDEF0", P + "ACCESS_BACKGROUND_LOCATION",
                    new String[]{P + "ACCESS_BACKGROUND_LOCATION"}, null),

            new Group("contacts", "通讯录", "\uD83D\uDC65", P + "READ_CONTACTS",
                    new String[]{P + "READ_CONTACTS", P + "WRITE_CONTACTS"}, null),

            new Group("sms", "短信", "\uD83D\uDCAC", P + "READ_SMS",
                    new String[]{P + "READ_SMS", P + "SEND_SMS", P + "RECEIVE_SMS"}, null),

            new Group("calllog", "通话记录", "\uD83D\uDCDE", P + "READ_CALL_LOG",
                    new String[]{P + "READ_CALL_LOG", P + "WRITE_CALL_LOG"}, null),

            new Group("phone", "电话与设备信息", "\u260E", P + "READ_PHONE_STATE",
                    new String[]{P + "READ_PHONE_STATE", P + "CALL_PHONE", P + "READ_PHONE_NUMBERS"}, null),

            new Group("calendar", "日历", "\uD83D\uDCC5", P + "READ_CALENDAR",
                    new String[]{P + "READ_CALENDAR", P + "WRITE_CALENDAR"}, null),

            new Group("media", "照片与视频", "\uD83D\uDDBC", P + "READ_MEDIA_IMAGES",
                    new String[]{P + "READ_MEDIA_IMAGES", P + "READ_MEDIA_VIDEO", P + "READ_MEDIA_AUDIO"}, null),

            new Group("storage", "存储", "\uD83D\uDDC2", P + "READ_EXTERNAL_STORAGE",
                    new String[]{P + "READ_EXTERNAL_STORAGE", P + "WRITE_EXTERNAL_STORAGE"}, null),

            new Group("notif", "通知", "\uD83D\uDD14", P + "POST_NOTIFICATIONS",
                    new String[]{P + "POST_NOTIFICATIONS"}, null),

            new Group("activity", "运动与健身", "\uD83C\uDFC3", P + "ACTIVITY_RECOGNITION",
                    new String[]{P + "ACTIVITY_RECOGNITION"}, null),

            new Group("body", "身体传感器", "\u2764", P + "BODY_SENSORS",
                    new String[]{P + "BODY_SENSORS"}, null),

            new Group("nearby", "附近设备", "\uD83D\uDCF6", P + "BLUETOOTH_CONNECT",
                    new String[]{P + "BLUETOOTH_CONNECT", P + "BLUETOOTH_SCAN",
                            P + "BLUETOOTH_ADVERTISE", P + "NEARBY_WIFI_DEVICES", P + "UWB_RANGING"}, null),
    };

    /** appops 组：不进批量表，只在应用详情里逐项读写。 */
    public static final Group[] OPS = {
            new Group("overlay", "悬浮窗 / 后台弹出", "\uD83E\uDE9F", "SYSTEM_ALERT_WINDOW",
                    null, new String[]{"SYSTEM_ALERT_WINDOW"}),

            new Group("bg_run", "后台运行", "\u26A1", "RUN_IN_BACKGROUND",
                    null, new String[]{"RUN_IN_BACKGROUND"}),

            new Group("boot", "自启动", "\uD83D\uDD01", "BOOT_COMPLETED",
                    null, new String[]{"BOOT_COMPLETED"}),

            new Group("clipboard", "读取剪贴板", "\uD83D\uDCCB", "READ_CLIPBOARD",
                    null, new String[]{"READ_CLIPBOARD"}),
    };

    private PermDefs() {
    }

    /** 该权限组里，任意一项被授予即视为“开”。 */
    public static boolean groupOn(Store.AppEntry app, Group g) {
        if (app == null || g.perms == null) return false;
        for (String p : g.perms) {
            if (app.granted(p)) return true;
        }
        return false;
    }

    /** 该应用是否申请了这个权限组（不论是否授予）。 */
    public static boolean groupRequested(Store.AppEntry app, Group g) {
        if (app == null || g.perms == null) return false;
        for (String p : g.perms) {
            if (app.perms.containsKey(p)) return true;
        }
        return false;
    }
}
