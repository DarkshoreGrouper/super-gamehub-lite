package com.xj.winemu.sidebar;

import android.util.Log;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Repairs launcher rows left empty by the previous Steam download flow. */
public final class SuperSteamLibraryRecord {
    private static final String PACKAGE_PREFIX = "com.steam.";
    private static final int STEAM_LAUNCH_TYPE = 1407;
    private static final String TAG = "SuperSteamLibrary";
    private static final ClassLoader LOADER = SuperSteamLibraryRecord.class.getClassLoader();
    private static final Class<?>[] NO_ARGS = new Class<?>[0];

    private SuperSteamLibraryRecord() {}

    public static String localId(String appId) {
        UUID id = UUID.nameUUIDFromBytes((PACKAGE_PREFIX + appId).getBytes(StandardCharsets.UTF_8));
        return "steam_local" + id;
    }

    public static void prepareForSave(Object entity) {
        try {
            String appId = (String) get(entity, "getSteamAppId");
            if (!validAppId(appId)) return;

            String packageName = (String) get(entity, "getPackage_str");
            if (packageName == null || packageName.isEmpty()) {
                set(entity, "setPackage_str", String.class, PACKAGE_PREFIX + appId);
            }
            String id = (String) get(entity, "getLocalGameId");
            if ((Integer) get(entity, "getId") <= 0 && (id == null || id.isEmpty())) {
                set(entity, "setLocalGameId", String.class, localId(appId));
            }
            set(entity, "setLaunchType", int.class, STEAM_LAUNCH_TYPE);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not prepare Steam library record", error);
        }
    }

    public static Object installedEntity(String appId) {
        if (!validAppId(appId)) return null;
        try {
            Object downloads = type("com.xj.standalone.steam.core.SteamDownloadManager").getField("a").get(null);
            Object installs = get(downloads, "l0");
            Object game = installs.getClass().getMethod("e", long.class).invoke(installs, Long.parseLong(appId));
            if (game == null) return null;

            Class<?> managerClass = type("com.xj.game.SteamGameManager");
            Object manager = managerClass.getField("a").get(null);
            String cover = "https://shared.steamstatic.com/store_item_assets/steam/apps/" + appId + "/header.jpg";
            Object entity = managerClass.getMethod("j", String.class, String.class, String.class)
                .invoke(manager, cover, appId, get(game, "getName"));
            set(entity, "setPackage_str", String.class, PACKAGE_PREFIX + appId);
            set(entity, "setLocalGameId", String.class, localId(appId));
            set(entity, "setFromSteamLib", boolean.class, true);
            set(entity, "setUseSteamVersion", boolean.class, true);
            set(entity, "setInGameLibrary", boolean.class, true);
            set(entity, "setLaunchType", int.class, STEAM_LAUNCH_TYPE);
            set(entity, "setCurrentOpenType", int.class, STEAM_LAUNCH_TYPE);
            return managerClass.getMethod("superSetSteamStartup", entity.getClass()).invoke(null, entity);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not read installed Steam metadata", error);
            return null;
        }
    }

    public static void repair(Object row) {
        try {
            if ((Integer) get(row, "getLaunchType") != STEAM_LAUNCH_TYPE) return;
            String packageName = (String) get(row, "getPackageName");
            if (packageName == null || !packageName.startsWith(PACKAGE_PREFIX)) return;
            String data = (String) get(row, "getData");
            if (data != null && !data.trim().isEmpty() && !"null".equals(data.trim())) return;

            String appId = packageName.substring(PACKAGE_PREFIX.length());
            Object entity = installedEntity(appId);
            if (entity == null) return;
            String localId = (String) get(row, "getLocalGameId");
            if (localId == null || localId.isEmpty()) localId = localId(appId);
            Integer gameId = (Integer) get(row, "getGameId");
            if (gameId != null && gameId > 0) set(entity, "setId", int.class, gameId);
            set(entity, "setLocalGameId", String.class, localId);
            set(entity, "setGameType", int.class, get(row, "getGameType"));
            Class<?> converter = type("com.xj.common.http.GsonConverter");
            Object gson = get(converter.getField("c").get(null), "a");
            String repaired = (String) gson.getClass().getMethod("toJson", Object.class).invoke(gson, entity);

            set(row, "setData", String.class, repaired);
            set(row, "setLocalGameId", String.class, localId);
            persist((Long) get(row, "get_id"), (String) get(row, "getUserId"), packageName, localId, repaired);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Could not repair Steam library record", error);
        }
    }

    private static void persist(long rowId, String userId, String packageName, String localId, String data)
            throws ReflectiveOperationException {
        Class<?> room = type("androidx.room.RoomDatabase");
        Object db = type("com.xj.common.data.db.GameSirUxDB").getMethod("access$getMDB$cp").invoke(null);
        if (db == null || rowId <= 0) return;

        Class<?> function = type("kotlin.jvm.functions.Function1");
        Class<?> continuation = type("kotlin.coroutines.Continuation");
        Object context = type("kotlin.coroutines.EmptyCoroutineContext").getField("INSTANCE").get(null);
        Method throwOnFailure = type("kotlin.ResultKt").getMethod("b", Object.class);
        Object completion = Proxy.newProxyInstance(LOADER, new Class<?>[]{continuation}, (proxy, method, args) -> {
            if ("getContext".equals(method.getName())) return context;
            if ("resumeWith".equals(method.getName())) {
                try {
                    throwOnFailure.invoke(null, args[0]);
                } catch (ReflectiveOperationException error) {
                    Log.w(TAG, "Could not save repaired Steam library record", error);
                }
            }
            return null;
        });
        Object update = Proxy.newProxyInstance(LOADER, new Class<?>[]{function}, (proxy, method, args) -> {
            if (!"invoke".equals(method.getName())) return null;
            return updateRow(args[0], rowId, userId, packageName, localId, data);
        });
        type("androidx.room.util.DBUtil").getMethod("f", room, boolean.class, boolean.class, function, continuation)
            .invoke(null, db, false, true, update, completion);
    }

    private static Object updateRow(Object connection, long rowId, String userId, String packageName,
                                    String localId, String data) throws ReflectiveOperationException {
        Class<?> sqlite = type("androidx.sqlite.SQLiteConnection");
        Class<?> statementClass = type("androidx.sqlite.SQLiteStatement");
        // An uninstall or a newer valid write can win the race with this repair.
        String sql = "UPDATE t_game_library SET data = ?, local_game_id = ?"
            + " WHERE id = ? AND user_id = ? AND package_name = ? AND launch_type = 1407"
            + " AND (data IS NULL OR trim(data) IN ('', 'null'))";
        Object statement = sqlite.getMethod("n0", String.class).invoke(connection, sql);
        try {
            Method bindText = statementClass.getMethod("B0", int.class, String.class);
            bindText.invoke(statement, 1, data);
            bindText.invoke(statement, 2, localId);
            statementClass.getMethod("g", int.class, long.class).invoke(statement, 3, rowId);
            bindText.invoke(statement, 4, userId);
            bindText.invoke(statement, 5, packageName);
            statementClass.getMethod("m0").invoke(statement);
        } finally {
            statementClass.getMethod("close").invoke(statement);
        }
        return type("kotlin.Unit").getField("a").get(null);
    }

    private static boolean validAppId(String appId) {
        if (appId == null || appId.isEmpty() || appId.length() > 10) return false;
        for (int i = 0; i < appId.length(); i++) {
            char digit = appId.charAt(i);
            if (digit < '0' || digit > '9') return false;
        }
        long id = Long.parseLong(appId);
        return id > 0 && id <= Integer.MAX_VALUE && appId.equals(Long.toString(id));
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, LOADER);
    }

    private static Object get(Object target, String name) throws ReflectiveOperationException {
        return target.getClass().getMethod(name, NO_ARGS).invoke(target);
    }

    private static void set(Object target, String name, Class<?> argument, Object value)
            throws ReflectiveOperationException {
        target.getClass().getMethod(name, argument).invoke(target, value);
    }
}
