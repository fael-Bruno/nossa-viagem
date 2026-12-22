package com.rbs.nossaviagem;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent intent) {
        final PendingResult result = goAsync();
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try { Scheduler.scheduleBlocking(app); }
            finally { result.finish(); }
        }).start();
    }
}
