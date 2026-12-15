package com.xj.winemu.sidebar;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.Toast;
import java.util.UUID;

public final class SuperSteamWebActions {
    private static final String DETAIL = "com.xj.landscape.launcher.ui.gamedetail.GameDetailActivity";
    private static final String REQUEST = "superSteamWebRequest";
    private static Pending pending;

    private SuperSteamWebActions() {}

    static boolean installed(int appId) {
        try {
            Class<?> manager = Class.forName("com.xj.standalone.steam.core.SteamDownloadManager");
            return Boolean.TRUE.equals(manager.getMethod("t0", int.class).invoke(manager.getField("a").get(null), appId));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return false;
        }
    }

    static void open(Activity host, long account, int appId, String title) {
        if (account <= 0 || account != SuperSteamWebSession.currentAccount() || appId <= 0) return;
        String id = Integer.toString(appId);
        String ticket = UUID.randomUUID().toString();
        pending = new Pending(ticket, account, id, SystemClock.elapsedRealtime() + 60_000);
        Intent intent = new Intent().setClassName(host, DETAIL);
        intent.putExtra("id", "0");
        intent.putExtra("type", "1");
        intent.putExtra("steamAppId", id);
        intent.putExtra("localAppName", title);
        intent.putExtra(REQUEST, ticket);
        try {
            host.startActivity(intent);
        } catch (RuntimeException exception) {
            pending = null;
            Toast.makeText(host, "Could not open this Steam game in GameHub", Toast.LENGTH_SHORT).show();
        }
    }

    // GameDetailActivity also accepts external intents. Only a tap in our WebView can create this ticket.
    public static boolean consume(Intent intent, String appId) {
        Pending request = pending;
        if (intent == null || request == null || !request.ticket.equals(intent.getStringExtra(REQUEST))
                || !request.appId.equals(appId)) return false;
        pending = null;
        intent.removeExtra(REQUEST);
        return SystemClock.elapsedRealtime() <= request.expiration
            && request.account == SuperSteamWebSession.currentAccount();
    }

    private static final class Pending {
        final String ticket;
        final long account;
        final String appId;
        final long expiration;

        Pending(String ticket, long account, String appId, long expiration) {
            this.ticket = ticket;
            this.account = account;
            this.appId = appId;
            this.expiration = expiration;
        }
    }
}
