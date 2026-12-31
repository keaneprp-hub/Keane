package app.rangerbt.probe;

import android.app.ActivityManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.media.AudioManager;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.webkit.WebView;

import java.util.Locale;

/** Read-only facts about the head unit. */
final class DeviceInfo {
    // Hidden BluetoothProfile constants, from the android-8.1.0_r1 source.
    private static final int A2DP_SINK = 11;
    private static final int AVRCP_CONTROLLER = 12;

    private DeviceInfo() {}

    static String screen(Context c, Display d) {
        DisplayMetrics real = new DisplayMetrics();
        d.getRealMetrics(real);
        Point usable = new Point();
        d.getSize(usable);
        PackageInfo web = WebView.getCurrentWebViewPackage();
        ActivityManager am = c.getSystemService(ActivityManager.class);
        return "แอปทดสอบ " + version(c) + "\nจอจริง " + real.widthPixels + "×" + real.heightPixels
                + ", ใช้ได้ " + usable.x + "×" + usable.y
                + "\ndensity " + real.densityDpi + " dpi (×" + real.density + ")"
                + "\nAndroid " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nรุ่น " + Build.MANUFACTURER + " / " + Build.MODEL + " / " + Build.HARDWARE
                + "\nWebView " + (web == null ? "ไม่มี" : web.versionName)
                // Android 8.1 refuses notification access on low-RAM builds.
                + "\nโหมดแรมต่ำ " + (am.isLowRamDevice() ? "ใช่ (อนุญาตการแจ้งเตือนไม่ได้)" : "ไม่ใช่");
    }

    private static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** Shows whether the phone is connected through Android itself or a separate vendor module. */
    static String bluetooth(Context c) {
        String audio = "Android เห็นเสียงเพลงกำลังเล่น: "
                + (c.getSystemService(AudioManager.class).isMusicActive() ? "ใช่" : "ไม่");
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) return "ระบบ Android ไม่มี Bluetooth\n" + audio;
        return "Bluetooth ของ Android: " + (a.isEnabled() ? "เปิด" : "ปิด")
                + ", จับคู่ไว้ " + a.getBondedDevices().size() + " เครื่อง"
                + "\nรับเสียง (A2DP sink): " + connection(a, A2DP_SINK)
                + "\nรับชื่อเพลง (AVRCP): " + connection(a, AVRCP_CONTROLLER)
                + "\n" + audio;
    }

    private static String connection(BluetoothAdapter a, int profile) {
        int s = a.getProfileConnectionState(profile);
        return s == BluetoothProfile.STATE_CONNECTED ? "เชื่อมต่อแล้ว"
                : s == BluetoothProfile.STATE_DISCONNECTED ? "ไม่ได้เชื่อมต่อ" : "รหัส " + s;
    }

    static String apps(Context c) {
        PackageManager pm = c.getPackageManager();
        StringBuilder sb = new StringBuilder();
        for (PackageInfo p : pm.getInstalledPackages(0)) {
            String label = String.valueOf(p.applicationInfo.loadLabel(pm));
            if (p.packageName.equals(c.getPackageName()) || !AppMatcher.matches(p.packageName, label)) {
                continue;
            }
            boolean system = (p.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            boolean opens = pm.getLaunchIntentForPackage(p.packageName) != null;
            sb.append(sb.length() == 0 ? "" : "\n").append(String.format(Locale.US, "• %s\n   %s  v%s%s%s",
                    label, p.packageName, p.versionName,
                    system ? "  [ระบบ]" : "", opens ? "  [เปิดได้]" : ""));
        }
        return sb.length() == 0 ? "ไม่พบ" : sb.toString();
    }
}
