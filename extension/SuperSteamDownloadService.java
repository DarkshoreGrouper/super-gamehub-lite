package com.xj.winemu.sidebar;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;

public final class SuperSteamDownloadService extends Service {
    private static final String TAG = "SuperSteamDownload";
    private static final String CHANNEL = "steam_game_downloads";
    private static final int NOTIFICATION_ID = 0x5310;
    private static final long DOWNLOAD_WAKE_TIMEOUT_MS = 6 * 60 * 60 * 1_000L;
    private static final String TRACK = "track";
    private static final String PAUSE = "pause";
    private static final String CANCEL = "cancel";
    private static final String APP_ID = "appId";
    private static final String TOKEN = "token";
    private static final String MANAGER = "com.xj.standalone.steam.core.SteamDownloadManager";
    private static volatile SuperSteamDownloadService running;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::refresh;
    private NotificationManager notifications;
    private PendingIntent openAppIntent;
    private PowerManager.WakeLock downloadWakeLock;
    private int requestedApp;
    private int endedApp;
    private long lastSeen;
    private int startId;
    private Snapshot current;
    private String token;
    private boolean actionPending;
    private boolean dismissed;
    private Object downloadManager;
    private Method getRunning;
    private Method pause;
    private Method cancel;

    public static void track(Context context, int appId) {
        if (appId <= 0) return;
        try {
            Intent intent = new Intent(context, SuperSteamDownloadService.class)
                .setAction(TRACK).putExtra(APP_ID, appId);
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not start Steam download foreground service", error);
        }
    }

    public static void requestNotifications(Activity activity) {
        if (Build.VERSION.SDK_INT < 33 || activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()
                || activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED) return;
            android.content.SharedPreferences prefs =
                activity.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE);
            if (prefs.getBoolean("asked_for_notifications", false)) return;
            prefs.edit().putBoolean("asked_for_notifications", true).apply();
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 0x5310);
        });
    }

    public static void finished(Object entity, String result) {
        SuperSteamDownloadService service = running;
        if (service == null) return;
        try {
            Snapshot snapshot = new Snapshot(entity);
            service.handler.post(() -> service.finish(snapshot, result));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read Steam download result", error);
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        if (launch != null) {
            openAppIntent = PendingIntent.getActivity(this, NOTIFICATION_ID, launch,
                PendingIntent.FLAG_IMMUTABLE);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Steam game downloads", NotificationManager.IMPORTANCE_LOW));
        }
        running = this;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        startId = id;
        if (intent == null) {
            stopSelfResult(id);
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (TRACK.equals(action)) {
            requestedApp = intent.getIntExtra(APP_ID, 0);
            if (endedApp == requestedApp) endedApp = 0;
            lastSeen = SystemClock.elapsedRealtime();
            Notification notification = notification(current, null);
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIFICATION_ID, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
                } else {
                    startForeground(NOTIFICATION_ID, notification);
                }
            } catch (RuntimeException error) {
                Log.w(TAG, "Could not promote Steam download foreground service", error);
                stopSelfResult(id);
                return START_NOT_STICKY;
            }
            keepCpuAwake();
            refresh();
        } else if (current != null && current.appId == intent.getIntExtra(APP_ID, 0)
            && token.equals(intent.getStringExtra(TOKEN))
            && action != null && action.startsWith(token + "/")) {
            action = action.substring(token.length() + 1);
            if ("dismiss".equals(action)) dismissed = true;
            else control(action);
        }
        return START_NOT_STICKY;
    }

    private void refresh() {
        handler.removeCallbacks(poll);
        try {
            Snapshot active = activeDownload();
            if (active != null && active.appId != endedApp) {
                lastSeen = SystemClock.elapsedRealtime();
                if (current == null || current.appId != active.appId) {
                    token = UUID.randomUUID().toString();
                    actionPending = false;
                    dismissed = false;
                    notifications.cancel(resultTag(active.appId), NOTIFICATION_ID);
                }
                current = active;
                if (!dismissed) notifications.notify(NOTIFICATION_ID, notification(current, null));
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read active Steam download", error);
        }
        long grace = current == null ? 60_000 : 5_000;
        if (SystemClock.elapsedRealtime() - lastSeen >= grace) {
            if (current == null) stopTracking();
            else finish(current, "Download stopped");
        } else {
            handler.postDelayed(poll, 1_000);
        }
    }

    private Snapshot activeDownload() throws ReflectiveOperationException {
        if (downloadManager == null) {
            Class<?> type = Class.forName(MANAGER);
            getRunning = type.getMethod("h0");
            pause = type.getMethod("C0", int.class);
            cancel = type.getMethod("E", int.class, boolean.class,
                Class.forName("kotlin.jvm.functions.Function1"));
            downloadManager = type.getField("a").get(null);
        }
        Object entity = getRunning.invoke(downloadManager);
        return entity == null ? null : new Snapshot(entity);
    }

    private void control(String action) {
        if (actionPending || (!PAUSE.equals(action) && !CANCEL.equals(action))) return;
        try {
            Snapshot active = activeDownload();
            if (active == null || active.appId != current.appId) return;
            if (PAUSE.equals(action)) pause.invoke(downloadManager, active.appId);
            else cancel.invoke(downloadManager, active.appId, false, null);
            actionPending = true;
            if (!dismissed) notifications.notify(NOTIFICATION_ID, notification(current, null));
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not " + action + " Steam download", error);
        }
    }

    private void finish(Snapshot snapshot, String result) {
        if (running != this || (current != null && current.appId != snapshot.appId)
            || (current == null && requestedApp != snapshot.appId)) return;
        notifications.notify(resultTag(snapshot.appId), NOTIFICATION_ID, notification(snapshot, result));
        endedApp = snapshot.appId;
        current = null;
        if (requestedApp == endedApp) requestedApp = 0;
        if (requestedApp == 0) {
            stopTracking();
        } else {
            lastSeen = SystemClock.elapsedRealtime();
            notifications.notify(NOTIFICATION_ID, notification(null, null));
            refresh();
        }
    }

    private void keepCpuAwake() {
        try {
            if (downloadWakeLock == null) {
                PowerManager power = getSystemService(PowerManager.class);
                if (power == null) return;
                downloadWakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,
                    getPackageName() + ":steam-download");
                downloadWakeLock.setReferenceCounted(false);
            }
            if (!downloadWakeLock.isHeld()) downloadWakeLock.acquire(DOWNLOAD_WAKE_TIMEOUT_MS);
        } catch (RuntimeException error) {
            Log.w(TAG, "Could not keep CPU awake during Steam download", error);
        }
    }

    private void releaseDownloadWakeLock() {
        if (downloadWakeLock != null && downloadWakeLock.isHeld()) downloadWakeLock.release();
    }

    private void stopTracking() {
        handler.removeCallbacks(poll);
        releaseDownloadWakeLock();
        stopForeground(true);
        stopSelfResult(startId);
    }

    private Notification notification(Snapshot snapshot, String result) {
        boolean ongoing = result == null;
        String title = snapshot == null ? "Steam game download" : snapshot.name;
        String detail = result;
        if (ongoing) {
            detail = snapshot == null ? "Preparing download…"
                : snapshot.percent + "% · " + speed(snapshot.speed);
        } else if ("Paused".equals(result)) {
            detail += " · " + snapshot.percent + "%";
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
            ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        builder.setContentTitle(title)
            .setContentText(detail)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setSmallIcon(ongoing ? android.R.drawable.stat_sys_download
                : android.R.drawable.stat_sys_download_done)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(ongoing);
        if (openAppIntent != null) builder.setContentIntent(openAppIntent);
        if (ongoing) {
            builder.setProgress(100, snapshot == null ? 0 : snapshot.percent,
                snapshot == null || snapshot.total <= 0);
            if (snapshot != null) {
                builder.setDeleteIntent(actionIntent("dismiss"));
                if (!actionPending) {
                    builder.addAction(0, "Pause", actionIntent(PAUSE));
                    builder.addAction(0, "Cancel", actionIntent(CANCEL));
                }
            }
        }
        return builder.build();
    }

    private PendingIntent actionIntent(String action) {
        Intent intent = new Intent(this, SuperSteamDownloadService.class)
            .setAction(token + "/" + action)
            .putExtra(APP_ID, current.appId).putExtra(TOKEN, token);
        return PendingIntent.getService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private static String resultTag(int appId) {
        return CHANNEL + "/" + appId;
    }

    static String speed(long bytesPerSecond) {
        if (bytesPerSecond >= 1_000_000) {
            return String.format(Locale.getDefault(), "%.1f MB/s", bytesPerSecond / 1_000_000.0);
        }
        if (bytesPerSecond >= 1_000) {
            return String.format(Locale.getDefault(), "%.1f kB/s", bytesPerSecond / 1_000.0);
        }
        return Math.max(0, bytesPerSecond) + " B/s";
    }

    @Override public void onDestroy() {
        if (running == this) running = null;
        handler.removeCallbacksAndMessages(null);
        releaseDownloadWakeLock();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    private static final class Snapshot {
        final int appId;
        final String name;
        final long total;
        final long speed;
        final int percent;

        Snapshot(Object entity) throws ReflectiveOperationException {
            Class<?> type = entity.getClass();
            appId = ((Number) type.getMethod("getSteamAppId").invoke(entity)).intValue();
            String gameName = (String) type.getMethod("getName").invoke(entity);
            name = gameName == null || gameName.trim().isEmpty() ? "Steam game " + appId : gameName;
            total = (Long) type.getMethod("getSize").invoke(entity);
            speed = (Long) type.getMethod("getSpeed").invoke(entity);
            float progress = (Float) type.getMethod("getProgress").invoke(entity);
            percent = Math.max(0, Math.min(100, (int) (progress * 100)));
        }
    }
}
