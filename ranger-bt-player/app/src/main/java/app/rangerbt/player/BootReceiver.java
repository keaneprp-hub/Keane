package app.rangerbt.player;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts listening when the unit starts. Opens nothing on the screen. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) ListenService.start(c);
    }
}
