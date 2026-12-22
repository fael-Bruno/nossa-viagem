package com.rbs.nossaviagem;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class NotifyReceiver extends BroadcastReceiver {
    public static final String CHANNEL = "viagem_lembretes";
    @Override public void onReceive(Context ctx, Intent intent) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Lembretes da viagem",
                NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription("Boletos e cofrinho da viagem");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(ctx, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, intent.getIntExtra("id", 1), open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
            ? new android.app.Notification.Builder(ctx, CHANNEL)
            : new android.app.Notification.Builder(ctx);
        b.setSmallIcon(android.R.drawable.ic_dialog_info)
         .setContentTitle(intent.getStringExtra("title"))
         .setContentText(intent.getStringExtra("body"))
         .setStyle(new android.app.Notification.BigTextStyle().bigText(intent.getStringExtra("body")))
         .setContentIntent(pi).setAutoCancel(true);
        nm.notify(intent.getIntExtra("id", 1), b.build());
    }
}
