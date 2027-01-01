package app.rangerbt.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/**
 * The unit's Wi-Fi, switched by hand. It shares a radio band with Bluetooth and makes the music stutter,
 * so once switched on here it goes off by itself when the covers are in. Wi-Fi that was switched on
 * anywhere else is left alone. Main thread only.
 */
final class CoverWifi {
    /** How long to go on without settling a single song, be it for want of a hotspot or of an answer. */
    private static final long PATIENCE_MS = 120_000;

    private final Context context;
    private final WifiManager wifi;
    private final ConnectivityManager connectivity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = this::giveUp;
    /** Whether it was switched on here, and so is to be switched off here. */
    private boolean borrowed;

    CoverWifi(Context context, Runnable onSwitched) {
        this.context = context;
        wifi = context.getSystemService(WifiManager.class);
        connectivity = context.getSystemService(ConnectivityManager.class);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                onSwitched.run();
            }
        }, new IntentFilter(WifiManager.WIFI_STATE_CHANGED_ACTION));
    }

    boolean isOn() {
        int state = wifi.getWifiState();
        return state == WifiManager.WIFI_STATE_ENABLED || state == WifiManager.WIFI_STATE_ENABLING;
    }

    void toggle() {
        boolean on = !isOn();
        if (!wifi.setWifiEnabled(on)) {
            say(R.string.wifi_refused);
            return;
        }
        borrowed = on;
        main.removeCallbacks(giveUp);
        if (on) main.postDelayed(giveUp, PATIENCE_MS);
    }

    /** A song has been settled, or none is left to look for. */
    void settled(boolean all) {
        if (!borrowed) return;
        if (!all) {
            main.removeCallbacks(giveUp);
            main.postDelayed(giveUp, PATIENCE_MS);
        } else if (connectivity.getActiveNetwork() != null) {
            giveBack(R.string.wifi_done);
        }
    }

    private void giveUp() {
        giveBack(connectivity.getActiveNetwork() == null ? R.string.wifi_no_net : R.string.wifi_no_answer);
    }

    private void giveBack(int why) {
        borrowed = false;
        main.removeCallbacks(giveUp);
        if (isOn() && wifi.setWifiEnabled(false)) say(why);
    }

    private void say(int text) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show();
    }
}
