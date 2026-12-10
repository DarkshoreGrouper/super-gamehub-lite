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
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;

/** Optional Valve client for the per-game Steam Client Version picker. */
public final class SuperSteamClient {
    private static final String TAG = "SuperSteamClient";
    private static final String NAME = "GameHub Steam 0403 (SteamClient023)";
    private static final String COMPONENT = "super-steam-0403-agent2";
    private static final String PREFIX_STEAM = "drive_c/Program Files (x86)/Steam";
    private static final String WINDOWS_STEAM = "C:\\Program Files (x86)\\Steam";
    private static final String DEPLOYED = ".super-steam-0403-agent2";
    private static final String COMPONENTS_URL = "https://github.com/The412Banner/bannerhub-api/"
        + "releases/download/Components/";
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
        return installed(context) ? "" : "66 MB download";
    }

    private static boolean ready(File path) {
        return new File(path, ".super-installed").isFile()
            && new File(path, "steamclient64.dll").isFile()
            && new File(path, "steamclient.dll").isFile()
            && new File(path, "agent/SteamAgent.exe").isFile();
    }

    public static String agentPath(String componentPath) {
        return new File(componentPath, "agent").getAbsolutePath();
    }

    /** Returns the installed Unix directory for 0403, or null for a stock client. */
    public static synchronized String deployForLaunch(String componentPath, String prefixPath) {
        File component = new File(componentPath);
        if (!COMPONENT.equals(component.getName())) return null;
        try {
            if (!ready(component)) throw new IOException("The Steam 0403 download is incomplete.");
            Path steam = prefixSteam(prefixPath);
            Path driveC = new File(prefixPath, "drive_c").toPath().toRealPath();
            if (Files.exists(steam.getParent(), LinkOption.NOFOLLOW_LINKS)
                    && !steam.getParent().toRealPath().startsWith(driveC)) {
                throw new IOException("The Steam destination is outside the Wine C: drive.");
            }
            if (!isDeployed(steam)) deploy(component.toPath(), steam);
            Log.i(TAG, "Starting SteamAgent2 from " + WINDOWS_STEAM);
            return steam.toString();
        } catch (IOException error) {
            Log.e(TAG, "Could not deploy Steam 0403 into the Wine prefix", error);
            throw new IllegalStateException("Could not deploy Steam 0403. " + error.getMessage(), error);
        }
    }

    public static String deployedWindowsPath(String unixPath, String prefixPath) {
        Path steam = prefixSteam(prefixPath);
        return steam.toString().equals(unixPath) && isDeployed(steam) ? WINDOWS_STEAM : null;
    }

    public static String escapeVdfPath(String path) {
        return path.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static Path prefixSteam(String prefixPath) {
        return new File(prefixPath, PREFIX_STEAM).toPath().toAbsolutePath().normalize();
    }

    private static boolean isDeployed(Path steam) {
        return Files.isDirectory(steam, LinkOption.NOFOLLOW_LINKS)
            && Files.isRegularFile(steam.resolve(DEPLOYED), LinkOption.NOFOLLOW_LINKS)
            && Files.isRegularFile(steam.resolve("steam.exe"), LinkOption.NOFOLLOW_LINKS)
            && Files.isRegularFile(steam.resolve("steamclient64.dll"), LinkOption.NOFOLLOW_LINKS);
    }

    private static void deploy(Path component, Path steam) throws IOException {
        Path parent = steam.getParent();
        Files.createDirectories(parent);
        Path staged = Files.createTempDirectory(parent, "super-steam-0403-");
        try {
            Files.walkFileTree(component, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes)
                        throws IOException {
                    Path relative = component.relativize(dir);
                    if (excludedFromDeploy(relative)) return FileVisitResult.SKIP_SUBTREE;
                    Files.createDirectories(staged.resolve(relative));
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                        throws IOException {
                    Path relative = component.relativize(file);
                    if (attributes.isRegularFile() && !excludedFromDeploy(relative)) {
                        Files.copy(file, staged.resolve(relative));
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            Files.copy(component.resolve("agent/SteamAgent.exe"), staged.resolve("steam.exe"));
            Files.createFile(staged.resolve(DEPLOYED));

            Path backup = parent.resolve("Steam.super-backup");
            boolean replaced = Files.exists(steam, LinkOption.NOFOLLOW_LINKS);
            if (replaced) {
                if (Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) {
                    throw new IOException("A Steam folder and its backup already exist in Program Files (x86).");
                }
                Files.move(steam, backup, StandardCopyOption.ATOMIC_MOVE);
            }
            try {
                Files.move(staged, steam, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException error) {
                if (replaced) {
                    try {
                        Files.move(backup, steam, StandardCopyOption.ATOMIC_MOVE);
                    } catch (IOException restoreError) {
                        error.addSuppressed(restoreError);
                    }
                }
                throw error;
            }
        } finally {
            removeTree(staged.toFile());
        }
    }

    private static boolean excludedFromDeploy(Path relative) {
        switch (relative.getName(0).toString()) {
            case "agent":
            case "steamapps":
            case "userdata":
            case "logs":
            case ".super-installed":
            case ".DS_Store":
            case "GameOverlayRenderer.log":
                return true;
            default:
                return false;
        }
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
                .setMessage("Download the GameHub Steam 0403 runtime and SteamAgent2 (66 MB).")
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
            Path prefix = staged.resolve("prefix");
            Files.createDirectory(prefix);
            Path archive = staged.resolve("component.tzst");
            update.accept("Downloading Steam 0403…");
            downloadWithRetry(COMPONENTS_URL + "08c498cef5c15d710d253681751068c1.tzst", 64897035L,
                "51f7f438b0442568d64c6b8173e6d9186468a89f4490c34650745c61ed6427a4", archive);
            extractComponent(archive, prefix);
            Path component = prefix.resolve("drive_c/Program Files (x86)/Steam");
            Path agent = component.resolve("agent");
            Files.createDirectory(agent);

            update.accept("Downloading SteamAgent2…");
            downloadWithRetry(COMPONENTS_URL + "44a86207563ca327ca74ea84293d8843.tzst", 1022529L,
                "5386d18616b6b1c011448461e413f53f73f7f3fbd13025c751dee3f97c7a9cd2", archive);
            extractComponent(archive, agent);
            Files.createFile(component.resolve(".super-installed"));
            if (!ready(component.toFile())) throw new IOException("Steam component files are missing.");
            Files.move(component, destination, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            removeTree(staged.toFile());
        }
    }

    private static void extractComponent(Path archive, Path component) throws Exception {
        // The picker extension compiles against the Android SDK. Resolve GameHub's
        // existing component extractor at runtime.
        Class<?> extractor = Class.forName("com.winemu.core.utils.TarCompressorUtils");
        Class<?> type = Class.forName(extractor.getName() + "$Type");
        Object zstd = type.getField("ZSTD").get(null);
        boolean unpacked = (Boolean) extractor.getMethod("c", type, File.class, File.class)
            .invoke(null, zstd, archive.toFile(), component.toFile());
        if (!unpacked) {
            throw new IOException("Could not unpack the Steam component.");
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

    private static void removeTree(File path) {
        File[] children = path.listFiles();
        if (children != null) {
            for (File child : children) removeTree(child);
        }
        if (path.exists() && !path.delete()) Log.w(TAG, "Could not clean installer staging data");
    }
}
