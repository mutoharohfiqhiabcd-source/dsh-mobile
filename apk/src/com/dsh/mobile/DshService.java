package com.dsh.mobile;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

/* loaded from: D:\1231\dsh-mobile\recover\classes.dex */
public class DshService extends Service {
    public static final String ACTION_START = "com.dsh.mobile.action.DSH_START";
    public static final String ACTION_STOP = "com.dsh.mobile.action.DSH_STOP";
    private static final String CHANNEL_ID = "dsh_running";
    private static final int NOTIF_ID = 42;
    private static final String TAG = "DshService";

    @Override // android.app.Service
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override // android.app.Service
    public int onStartCommand(Intent intent, int i, int i2) {
        if (ACTION_STOP.equals(intent == null ? null : intent.getAction())) {
            Log.i(TAG, "stop requested from notification");
            MainActivity.stopSharedServer();
            stopForeground(true);
            stopSelf();
            return 2;
        }
        startInForeground();
        return 1;
    }

    private void startInForeground() {
        NotificationManager notificationManager = (NotificationManager) getSystemService(NotificationManager.class);
        if (notificationManager != null && notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
            NotificationChannel notificationChannel = new NotificationChannel(CHANNEL_ID, "DSH 运行状态", 2);
            notificationChannel.setDescription("DSH 在后台运行时的常驻通知");
            notificationChannel.setShowBadge(false);
            notificationManager.createNotificationChannel(notificationChannel);
        }
        PendingIntent activity = PendingIntent.getActivity(this, 0, new Intent(this, (Class<?>) MainActivity.class).setFlags(536870912), 201326592);
        PendingIntent service = PendingIntent.getService(this, 1, new Intent(this, (Class<?>) DshService.class).setAction(ACTION_STOP), 201326592);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID);
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("DSH 正在运行").setContentText("点按返回 DSH；在通知里可直接停止").setOngoing(true).setShowWhen(false).setContentIntent(activity).addAction(android.R.drawable.ic_menu_close_clear_cancel, "停止 DSH", service);
        startForeground(NOTIF_ID, builder.build());
    }

    @Override // android.app.Service
    public void onTaskRemoved(Intent intent) {
        Log.i(TAG, "onTaskRemoved: keep service running");
        super.onTaskRemoved(intent);
    }
}
