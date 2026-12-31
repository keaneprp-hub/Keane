package android.tw.john;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class SkipOnPhone extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        TWUtil.skipOnPhone();
    }
}
