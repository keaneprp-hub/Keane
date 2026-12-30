package app.rangerbt.probe;

import android.app.Application;

/** Owns the probes so they keep recording while the stock Bluetooth screen is in front. */
public final class ProbeApp extends Application {
    MediaProbe media;
    BroadcastProbe broadcasts;

    @Override
    public void onCreate() {
        super.onCreate();
        media = new MediaProbe(this);
        broadcasts = new BroadcastProbe(this);
        broadcasts.start();
    }
}
