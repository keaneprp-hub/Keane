package app.rangerbt.probe;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Looks at the head unit's own Bluetooth app (com.tw.bt on TopWay units) without running any of it.
 * On these units the phone is linked to a separate module, so Android's Bluetooth stays off and the
 * song never becomes a media session. TwModule talks to that module; nothing here does.
 */
final class VendorApp {
    static final String PKG = "com.tw.bt";
    /** The maker's libraries: they show why the channel can or cannot be opened. */
    private static final String[] LIBRARY_DIRS = {"/system/lib", "/system/framework", "/vendor/lib"};
    private static final long MAX_LIBRARY = 8 << 20;
    private static final String EXPORT_NAME = "bt-app-info.zip";

    private VendorApp() {}

    /** Names of broadcasts the app may send. Slow, call it off the main thread. */
    static Set<String> findActions(Context c) {
        Set<String> out = new TreeSet<>();
        ApplicationInfo app = info(c);
        if (app == null) return out;
        for (File f : codeFiles(app)) {
            try {
                if (!f.getName().endsWith(".apk")) {
                    ActionScanner.scan(read(new FileInputStream(f)), out);
                    continue;
                }
                try (ZipFile zip = new ZipFile(f)) {
                    for (ZipEntry e : Collections.list(zip.entries())) {
                        if (e.getName().endsWith(".dex")) ActionScanner.scan(read(zip.getInputStream(e)), out);
                    }
                }
            } catch (IOException ignored) {
                // Unreadable files are reported by export(); the fixed action names still work.
            }
        }
        return out;
    }

    static String summary(Context c) {
        return PKG + ": " + (info(c) == null ? "ไม่มีในจอนี้" : "พบ")
                + "\nช่องของผู้ผลิต (TWUtil): " + (TwModule.present() ? "มี" : "ไม่มี")
                + "\npersist.tw.bt.module: " + property("persist.tw.bt.module");
    }

    /**
     * Copies the app's code files, the maker's libraries and a short report into this app's own
     * folder on every storage volume, so the owner can take them away with the file manager.
     * Returns the paths written.
     */
    static List<String> export(Context c) throws IOException {
        ApplicationInfo app = info(c);
        if (app == null) throw new IOException("ไม่พบ " + PKG);
        List<String> written = new ArrayList<>();
        IOException last = null;
        for (File dir : c.getExternalFilesDirs(null)) {
            if (dir == null) continue;
            File target = new File(dir, EXPORT_NAME);
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(target))) {
                StringBuilder report = new StringBuilder(report(c));
                List<File> files = codeFiles(app);
                files.addAll(libraries());
                for (File f : files) {
                    report.append("\nfile ").append(f).append(" ").append(f.length());
                    try (InputStream in = new FileInputStream(f)) {
                        zip.putNextEntry(new ZipEntry(f.getParentFile().getName() + "/" + f.getName()));
                        copy(in, zip);
                    } catch (FileNotFoundException e) {
                        report.append(" unreadable");
                    }
                }
                zip.putNextEntry(new ZipEntry("report.txt"));
                zip.write(report.toString().getBytes(StandardCharsets.UTF_8));
                written.add(target.getPath());
            } catch (IOException e) {
                last = e;
            }
        }
        if (written.isEmpty()) throw last != null ? last : new IOException("ไม่มีที่เก็บไฟล์");
        return written;
    }

    /** Facts about the software only: no serial number, phone name or address. */
    private static String report(Context c) {
        StringBuilder sb = new StringBuilder(summary(c)).append("\n\n");
        PackageManager pm = c.getPackageManager();
        try {
            PackageInfo p = pm.getPackageInfo(PKG, PackageManager.GET_ACTIVITIES
                    | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS);
            sb.append("sharedUserId ").append(p.sharedUserId).append("\n");
            components(sb, "activity", p.activities);
            components(sb, "service", p.services);
            components(sb, "receiver", p.receivers);
        } catch (PackageManager.NameNotFoundException e) {
            sb.append("not installed\n");
        }
        sb.append("\nvendor packages:\n");
        for (PackageInfo p : pm.getInstalledPackages(0)) {
            if (p.packageName.startsWith("com.tw.")) sb.append(p.packageName).append("\n");
        }
        sb.append("\nactions found:\n");
        for (String a : findActions(c)) sb.append(a).append("\n");
        Class<?> tw = TwModule.find();
        if (tw != null) {
            sb.append("\n").append(TwModule.CLASS).append(":\n");
            for (Object o : tw.getDeclaredConstructors()) sb.append(o).append("\n");
            for (Method m : tw.getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers())) sb.append(m).append("\n");
            }
        }
        return sb.toString();
    }

    private static void components(StringBuilder sb, String kind, ComponentInfo[] all) {
        if (all == null) return;
        for (ComponentInfo i : all) {
            String permission = i instanceof ServiceInfo ? ((ServiceInfo) i).permission
                    : ((ActivityInfo) i).permission;
            sb.append(kind).append(" ").append(i.name).append(i.exported ? " exported" : "")
                    .append(permission == null ? "" : " needs " + permission).append("\n");
        }
    }

    private static ApplicationInfo info(Context c) {
        try {
            return c.getPackageManager().getApplicationInfo(PKG, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    /** System apps often keep their code beside the APK, in oat/<cpu>/, instead of inside it. */
    private static List<File> codeFiles(ApplicationInfo app) {
        List<File> out = new ArrayList<>();
        File apk = new File(app.sourceDir);
        out.add(apk);
        File[] cpus = new File(apk.getParentFile(), "oat").listFiles();
        if (cpus == null) return out;
        for (File cpu : cpus) {
            File[] files = cpu.listFiles();
            if (files != null) Collections.addAll(out, files);
        }
        return out;
    }

    private static List<File> libraries() {
        List<File> out = new ArrayList<>();
        for (String dir : LIBRARY_DIRS) {
            File[] files = new File(dir).listFiles((parent, name) -> name.matches("(lib|com\\.)?tw.*"));
            if (files == null) continue;
            for (File f : files) if (f.isFile() && f.length() <= MAX_LIBRARY) out.add(f);
        }
        return out;
    }

    private static String property(String name) {
        try {
            Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, name);
            return v == null || v.toString().isEmpty() ? "ไม่ได้ตั้งไว้" : v.toString();
        } catch (ReflectiveOperationException e) {
            return "อ่านไม่ได้";
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(s, out);
            return out.toByteArray();
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
    }
}
