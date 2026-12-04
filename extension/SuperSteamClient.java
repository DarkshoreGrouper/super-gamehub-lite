package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Optional Valve client for the per-game Steam Client Version picker. */
public final class SuperSteamClient {
    private static final String TAG = "SuperSteamClient";
    private static final String NAME = "GameHub Steam (SteamClient023)";
    private static final String COMPONENT = "super-steam-agent-1794536281";
    private static final String STOCK_URL = "https://github.com/Producdevity/gamehub-lite-api/"
        + "releases/download/Components/steam_9866233.tar.zst";
    private static final String RUNTIME_URL = "https://cdn.cloudflare.steamstatic.com/client/"
        + "bins_win64.zip.119a215939f1426cff28bdf03a5c55fcd865720c";
    private static final String[] RUNTIME_FILES = {
        "steamclient.dll", "steamclient64.dll",
        "tier0_s.dll", "tier0_s64.dll", "vstdlib_s.dll", "vstdlib_s64.dll"
    };
    private static final ExecutorService INSTALLER = Executors.newSingleThreadExecutor();
    private static boolean installing;

    private SuperSteamClient() {}

    private static File selection(Context context, String gameId) {
        String key = android.util.Base64.encodeToString(
            gameId.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP);
        return new File(context.getFilesDir(), "super-steam-client-" + key);
    }

    private static File directory(Context context) {
        // ImageFs stores stock components here in both the UI and Wine processes.
        return new File(context.getFilesDir(), "usr/home/components/" + COMPONENT);
    }

    public static boolean installed(Context context) {
        return ready(directory(context));
    }

    public static String rowHint(Context context) {
        return installed(context) ? "" : "107 MB download";
    }

    private static boolean ready(File path) {
        if (!new File(path, ".super-installed").isFile()) return false;
        return Arrays.stream(RUNTIME_FILES).allMatch(name -> new File(path, name).isFile());
    }

    public static String selectedPath(Context context, String gameId) {
        if (!selection(context, gameId).isFile()) return null;
        File path = directory(context);
        return ready(path) ? path.getAbsolutePath() : null;
    }

    public static String selectedName(Context context, String gameId, String original) {
        return selectedPath(context, gameId) == null ? original : NAME;
    }

    public static void selectStock(Context context, String gameId) {
        File saved = selection(context, gameId);
        if (saved.isFile() && !saved.delete()) Log.w(TAG, "Could not clear Steam client selection");
    }

    public static void bindPickerRow(Dialog dialog, View row, String gameId) {
        row.setOnClickListener(view -> {
            Context context = dialog.getContext();
            if (installed(context)) {
                select(dialog, gameId);
                return;
            }
            new AlertDialog.Builder(context)
                .setTitle(NAME)
                .setMessage("Download the GameHub component and the updated Steam runtime (107 MB).")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Download", (prompt, which) -> activate(dialog, gameId))
                .show();
        });
    }

    private static void select(Dialog dialog, String gameId) {
        if (!dialog.isShowing()) return;
        Context context = dialog.getContext();
        try {
            selection(context, gameId).createNewFile();
        } catch (IOException error) {
            Log.w(TAG, "Could not save Steam client selection", error);
            Toast.makeText(context, "Could not save the Steam client selection.", Toast.LENGTH_LONG).show();
            return;
        }
        dialog.dismiss();
        Context current = context;
        while (current instanceof ContextWrapper && !(current instanceof Activity)) {
            current = ((ContextWrapper) current).getBaseContext();
        }
        if (current instanceof Activity && !((Activity) current).isFinishing()) {
            ((Activity) current).recreate();
        }
    }

    private static void activate(Dialog picker, String gameId) {
        AlertDialog progress = new AlertDialog.Builder(picker.getContext())
            .setTitle(NAME)
            .setMessage("Preparing download…")
            .setPositiveButton(android.R.string.ok, null)
            .setCancelable(false)
            .create();
        progress.show();
        progress.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        prepare(picker.getContext(), progress::setMessage, failure -> {
            if (failure == null) {
                progress.dismiss();
                select(picker, gameId);
            } else {
                progress.setMessage(failure);
                progress.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            }
        });
    }

    private static synchronized void prepare(Context context, Consumer<String> update,
                                             Consumer<String> complete) {
        if (installing) {
            complete.accept("The client is already downloading.");
            return;
        }
        File destination = directory(context);
        if (ready(destination)) {
            complete.accept(null);
            return;
        }
        installing = true;
        Handler main = new Handler(Looper.getMainLooper());
        INSTALLER.execute(() -> {
            String failure = null;
            try {
                install(destination.toPath(), progress -> main.post(() -> update.accept(progress)));
            } catch (Exception error) {
                Log.w(TAG, "Steam client installation failed", error);
                failure = "Installation failed. " + error.getMessage();
            } finally {
                synchronized (SuperSteamClient.class) {
                    installing = false;
                }
            }
            String result = failure;
            main.post(() -> complete.accept(result));
        });
    }

    private static void install(Path destination, Consumer<String> update) throws Exception {
        Files.createDirectories(destination.getParent());
        Path staged = Files.createTempDirectory(destination.getParent(), "super-steam-install-");
        try {
            Path component = staged.resolve("component");
            Files.createDirectory(component);
            Path stockArchive = staged.resolve("stock.tar.zst");
            update.accept("Downloading the GameHub Steam component…");
            downloadWithRetry(STOCK_URL, 41821882L,
                "9e70b20fcf90ec9ea37b5e0e271c14031d9856cbfc384ee66c3a00396b17f59a", stockArchive);
            extractStock(stockArchive, component);
            Files.delete(stockArchive);

            Path runtimeArchive = staged.resolve("runtime.zip");
            update.accept("Downloading the SteamClient023 runtime…");
            downloadWithRetry(RUNTIME_URL, 64658652L,
                "5c9337cc6712adc696db81d483cc63663559bcf8604539f6b745883f505526d6", runtimeArchive);
            update.accept("Installing the Steam runtime…");
            extractRuntime(runtimeArchive, component);
            Files.createFile(component.resolve(".super-installed"));
            Files.move(component, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            removeTree(staged.toFile());
        }
    }

    private static void extractStock(Path archive, Path component) throws Exception {
        // The picker extension compiles against the Android SDK. Resolve GameHub's
        // existing component extractor at runtime.
        Class<?> extractor = Class.forName("com.winemu.core.utils.TarCompressorUtils");
        Class<?> type = Class.forName(extractor.getName() + "$Type");
        Object zstd = type.getField("ZSTD").get(null);
        boolean unpacked = (Boolean) extractor.getMethod("c", type, File.class, File.class)
            .invoke(null, zstd, archive.toFile(), component.toFile());
        if (!unpacked || !Files.isRegularFile(component.resolve("steamclient64.dll"))) {
            throw new IOException("Could not unpack the GameHub Steam component.");
        }
    }

    private static void downloadWithRetry(String url, long size, String checksum, Path archive)
            throws Exception {
        try {
            download(url, size, checksum, archive);
        } catch (IOException first) {
            Log.w(TAG, "Retrying Steam component download", first);
            download(url, size, checksum, archive);
        }
    }

    private static void download(String url, long size, String checksum, Path archive) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("Download returned HTTP " + status + ".");
        }
        try (InputStream in = new DigestInputStream(connection.getInputStream(), hash);
             OutputStream out = Files.newOutputStream(archive)) {
            byte[] buffer = new byte[65536];
            long remaining = size;
            for (int count; (count = in.read(buffer)) != -1;) {
                remaining -= count;
                if (remaining < 0) throw new IOException("Unexpected download size.");
                out.write(buffer, 0, count);
            }
            if (remaining != 0) throw new IOException("Incomplete download.");
        } finally {
            connection.disconnect();
        }
        StringBuilder actual = new StringBuilder();
        for (byte value : hash.digest()) {
            int unsigned = value & 0xff;
            actual.append(Character.forDigit(unsigned >>> 4, 16));
            actual.append(Character.forDigit(unsigned & 0xf, 16));
        }
        if (!checksum.contentEquals(actual)) throw new IOException("Download checksum mismatch.");
    }

    private static void extractRuntime(Path archive, Path component) throws IOException {
        // Valve prefixes these packages with a 20-byte header.
        try (DataInputStream raw = new DataInputStream(Files.newInputStream(archive))) {
            raw.readFully(new byte[20]);
            try (ZipInputStream zip = new ZipInputStream(raw)) {
                Set<String> remaining = new HashSet<>(Arrays.asList(RUNTIME_FILES));
                for (ZipEntry entry; !remaining.isEmpty() && (entry = zip.getNextEntry()) != null;) {
                    String name = entry.getName();
                    if (!entry.isDirectory() && remaining.remove(name)) {
                        Files.copy(zip, component.resolve(name), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                if (!remaining.isEmpty()) {
                    throw new IOException("The Valve package is missing " + String.join(", ", remaining));
                }
            }
        }
    }

    private static void removeTree(File path) {
        File[] children = path.listFiles();
        if (children != null) {
            for (File child : children) removeTree(child);
        }
        if (path.exists() && !path.delete()) Log.w(TAG, "Could not clean installer staging data");
    }
}
