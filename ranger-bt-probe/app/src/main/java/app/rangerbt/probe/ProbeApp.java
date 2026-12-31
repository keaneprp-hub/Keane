package app.rangerbt.probe;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import java.util.Set;

/** Owns the probes so they keep recording while the stock Bluetooth screen is in front. */
public final class ProbeApp extends Application {
    MediaProbe media;
    BroadcastProbe broadcasts;
    TwModule module;

    @Override
    public void onCreate() {
        super.onCreate();
        media = new MediaProbe(this);
        broadcasts = new BroadcastProbe(this);
        broadcasts.start();
        module = new TwModule();
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Set<String> found = VendorApp.findActions(this);
            main.post(() -> broadcasts.watch(found));
        }, "find-actions").start();
    }
}
