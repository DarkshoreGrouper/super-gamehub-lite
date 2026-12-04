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
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Optional Valve client for the per-game Steam Client Version picker. */
public final class SuperSteamClient {
    private static final String TAG = "SuperSteamClient";
    private static final String NAME = "Valve Steam (SteamClient023)";
    private static final String BUILD = "1794536281";
    private static final String COMPONENT = "super-steam-" + BUILD + "-2";
    private static final String CDN = "https://cdn.cloudflare.steamstatic.com/client/";
    private static final ExecutorService INSTALLER = Executors.newSingleThreadExecutor();
    private static boolean installing;

    // Snapshot from Valve's steam_client_win64 manifest. Use its default Steam executable.
    private static final String[][] PACKAGES = {
        {"tenfoot_images_all.zip.86419c7a56c12dd107b5e0d46f50c8a9b121f3cc", "6582204", "990676bc29d01736477c6b571b5048258a6156284ef242503112fc68567cbf01"},
        {"steamui_websrc_all.zip.6b12af2378a42fe50e9fc3d8b636c5679e917581", "35981544", "c4ef0ef15369de9076657e67af5b218d95d71402ed3f92a1b3d096fb06a7b69b"},
        {"resources_misc_all.zip.99ed79ed868d732d8e9e9a45444b8f003191e3dd", "4317962", "187e562403c7544af7162e08baf7677d030ad6f60947c2cdc7dcbcbf0a7a7fe6"},
        {"resources_hidpi_all.zip.a110d78e994c028dc1c412951e87a0c4e9c819f7", "98371", "5bdb97ec734f035c1d06a59b62980028b1b05b920c544ae3673b1a515d3d507e"},
        {"resources_all.zip.641e9eb30f1b8d771a28818779c8cbcc79e4f04b", "4302726", "711185e036f0b82efb2aa83341cfea3b2dfed511c532ae75b061b5e6d0a3d9c7"},
        {"strings_en_all.zip.feda688b91f12c45b6e576c6ca63705793617543", "114068", "920283d1b37cd256b9f9bb48a81dea72da0cf7cca86cfefcb2313d9433713146"},
        {"strings_all.zip.93ea36a0c61c152f06f19f63d24b61ff80bcae40", "3995770", "b0d2e3d669df3df77a005c2fad2f4e4e9f564d1b1a44ae15c3b5a0193330874e"},
        {"public_all.zip.d42bb278ed29446f3636f529f7f779a9bfa83a97", "32358864", "0a2e5641b37e30084a457bd4e0d740f1e6c477ca779190fd6365b8f97041cb00"},
        {"bins_hardware_all.zip.e65a97a5ff9cc871c6eb6ce53f1b7d334ad534b6", "386536", "972b1c47706efcd9dc3bb668e9a17599d1b4300481e83697128defb97b0f5f54"},
        {"steamui_websrc_sounds_all.zip.74727ca40ef88c5012bb631488fd285418dce825", "4676203", "c823bd39d234e7d9a5fdb5ec6605eae3f175e52bb847725e8826ff526a61641c"},
        {"steamui_websrc_movies_all.zip.40e78cdda48e9a8a74baf614e0cdc7a6b96d26d1", "10900690", "885a32533327f0fd5ea98e6c6f13552e965cab4852dad7ce9ccf3d929d726b5b"},
        {"bins_codecs_win64.zip.8216c755efbb8503887f2fff15f958cf4b05157d", "13244990", "532799cfdfba17fc60a19b86e5d1ded28b9bef01bf9c50bb21f9fac73caa8204"},
        {"bins_misc_win64.zip.4c1d0b49bd099b4f2cc0830903cdc78f9a5ecb9f", "16947706", "5f19b284da85622418e4bfc1a5cc8e76684633b1f12ec06c7a8c82676edbf7b6"},
        {"bins_hardware_win64.zip.827a01a60b8b7fd6c3df0f00c938f6c97b03276b", "8537645", "0c6dbf35a61502b59da0477e09aa212b0acf0ef542815eb5f357feb264dadc62"},
        {"bins_win64.zip.119a215939f1426cff28bdf03a5c55fcd865720c", "64658652", "5c9337cc6712adc696db81d483cc63663559bcf8604539f6b745883f505526d6"},
        {"bins_cef_win64.zip.c5d42279d6cd6d180eafa9297eddcf77badc871a", "148409167", "2e6056fc7f8f23b7703b2e5dd4fd4cfdaf17942349afc58094e1c00f250ddcee"},
        {"bins_webhelpers_win64.zip.68246d7b67427fae6b7dc9d6aafb56c2f89b4add", "3680781", "d4343a78e7807b0044fc1ceca69b13f5d934eb4f82e4f0d4068c9833651e6b08"},
        {"steam_win64.zip.42bca491d43dcfea62720044b1b8abdbb185b3fc", "2696423", "3f23dea515f9ef1470fd69283603f6852a823598de0b11f743f97592e27bf49f"},
    };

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
        if (installed(context)) return "";
        return hasPayload(directory(context)) ? "Repair Steam launcher" : "362 MB download from Valve";
    }

    private static boolean ready(File path) {
        return hasPayload(path)
            && Files.isRegularFile(new File(path, "steam.exe").toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean hasPayload(File path) {
        return path != null && new File(path, "steamclient64.dll").isFile()
            && new File(path, "bin/cef/cef.win64/steamwebhelper.exe").isFile()
            && new File(path, ".super-installed").isFile();
    }

    public static boolean isValvePath(String path) {
        return path != null && new File(path).getName().equals(COMPONENT);
    }

    private static final String PREFIX_CLIENT = "SuperSteam";
    private static final Pattern INSTALL_DIR = Pattern.compile(
        "(?im)^\\s*\"installdir\"\\s+\"([^\"\\r\\n]+)\"");

    public static List<String> launchArguments(String componentPath, String prefixPath,
                                               String originalSteamApps, int appId) {
        try {
            String id = Integer.toUnsignedString(appId);
            Path client = preparePrefixClient(new File(componentPath).toPath(),
                new File(prefixPath, "drive_c").toPath());
            linkGame(client, new File(originalSteamApps).toPath(), id);
            Log.i(TAG, "Starting Valve Steam from C: for app " + id);
            // Use software rendering for the Steam sign-in UI inside the Wine container.
            return Arrays.asList("C:\\" + PREFIX_CLIENT + "\\steam.exe", "-cef-disable-gpu",
                "-applaunch", id);
        } catch (IOException error) {
            Log.e(TAG, "Unable to prepare writable Valve Steam install", error);
            throw new IllegalStateException("Could not prepare the Valve Steam install on C:. "
                + error.getMessage(), error);
        }
    }

    private static synchronized Path preparePrefixClient(Path source, Path driveC) throws IOException {
        if (!Files.isDirectory(driveC)) throw new IOException("Wine C: drive is unavailable.");
        Path client = driveC.resolve(PREFIX_CLIENT);
        if (!ready(client.toFile())) {
            Path staging = Files.createTempDirectory(driveC, "super-steam-setup-");
            try {
                Files.walkFileTree(source, new SimpleFileVisitor<Path>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes)
                            throws IOException {
                        Path relative = source.relativize(dir);
                        if (!source.equals(dir) && excludedSeedEntry(relative)) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        Files.createDirectories(staging.resolve(relative));
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                            throws IOException {
                        Path relative = source.relativize(file);
                        if (attributes.isRegularFile() && !excludedSeedEntry(relative)) {
                            Files.copy(file, staging.resolve(relative));
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
                if (!ready(staging.toFile())) throw new IOException("Steam client files are incomplete.");
                Files.move(staging, client, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                removeTree(staging.toFile());
            }
        }

        Path probe = Files.createTempFile(client, "super-write-test-", ".tmp");
        Files.delete(probe);
        return client;
    }

    private static boolean excludedSeedEntry(Path relative) {
        switch (relative.getName(0).toString().toLowerCase(Locale.ROOT)) {
            case "steamapps":
            case "config":
            case "userdata":
            case "logs":
            case "dumps":
            case "appcache":
            case "steamapps_bak":
                return true;
            default:
                return false;
        }
    }

    private static synchronized void linkGame(Path client, Path sourceSteamApps, String appId)
            throws IOException {
        String name = "appmanifest_" + appId + ".acf";
        Path sourceManifest = sourceSteamApps.resolve(name);
        if (!Files.isRegularFile(sourceManifest)) {
            throw new IOException("GameHub’s Steam manifest is missing.");
        }
        Matcher match = INSTALL_DIR.matcher(new String(Files.readAllBytes(sourceManifest),
            java.nio.charset.StandardCharsets.UTF_8));
        if (!match.find()) throw new IOException("The Steam manifest has no install folder.");
        String folder = match.group(1);
        if (folder.equals(".") || folder.equals("..") || folder.contains("/")
                || folder.contains("\\") || folder.contains(":")) {
            throw new IOException("Invalid game install folder.");
        }
        Path sourceGame = sourceSteamApps.resolve("common").resolve(folder).toRealPath();
        Path steamApps = client.resolve("steamapps");
        Path destination = steamApps.resolve("common").resolve(folder);
        Files.createDirectories(destination.getParent());
        if (!Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            Files.createSymbolicLink(destination, sourceGame);
        } else if (!Files.isSameFile(destination, sourceGame)) {
            throw new IOException("Steam already has a different game folder for this title.");
        }

        Path manifest = steamApps.resolve(name);
        if (!Files.exists(manifest, LinkOption.NOFOLLOW_LINKS)) {
            Path staged = Files.createTempFile(steamApps, "appmanifest-", ".tmp");
            try {
                Files.copy(sourceManifest, staged, StandardCopyOption.REPLACE_EXISTING);
                Files.move(staged, manifest, StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(staged);
            }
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
            boolean repair = hasPayload(directory(context));
            new AlertDialog.Builder(context)
                .setTitle(NAME)
                .setMessage(repair
                    ? "Restore Valve’s Steam launcher. Download about 2.4 MB."
                    : "Download 362 MB from Valve. Installation uses about 1 GB of storage.")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(repair ? "Repair" : "Download", (prompt, which) -> activate(dialog, gameId))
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
                if (hasPayload(destination)) {
                    main.post(() -> update.accept("Restoring Valve’s Steam launcher…"));
                    repairLauncher(destination.toPath());
                } else {
                    install(destination.toPath(),
                        progress -> main.post(() -> update.accept(progress)));
                }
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

    private static void repairLauncher(Path destination) throws Exception {
        Path staged = Files.createTempDirectory(destination.getParent(), "super-steam-repair-");
        try {
            Path archive = staged.resolve("launcher.zip");
            downloadWithRetry(PACKAGES[PACKAGES.length - 1], archive);
            extract(archive, staged);
            Path launcher = staged.resolve("steam.exe");
            if (!Files.isRegularFile(launcher)) throw new IOException("Steam launcher is missing.");
            Files.move(launcher, destination.resolve("steam.exe"),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            removeTree(staged.toFile());
        }
    }

    private static void install(Path destination, Consumer<String> update) throws Exception {
        Files.createDirectories(destination.getParent());
        Path staged = Files.createTempDirectory(destination.getParent(), "super-steam-install-");
        try {
            for (int index = 0; index < PACKAGES.length; index++) {
                update.accept("Installing Steam client (" + (index + 1) + "/" + PACKAGES.length + ")…");
                String[] component = PACKAGES[index];
                Path archive = Files.createTempFile(staged.getParent(), "steam-package-", ".zip");
                try {
                    downloadWithRetry(component, archive);
                    extract(archive, staged);
                } catch (IOException error) {
                    String name = component[0].split("\\.zip", 2)[0];
                    throw new IOException(name + " · " + error.getMessage(), error);
                } finally {
                    Files.deleteIfExists(archive);
                }
            }
            if (!Files.isRegularFile(staged.resolve("steam.exe"))
                    || !Files.isRegularFile(staged.resolve("steamclient64.dll"))
                    || !Files.isRegularFile(staged.resolve("bin/cef/cef.win64/steamwebhelper.exe"))) {
                throw new IOException("Steam executables are missing.");
            }
            Files.write(staged.resolve("steam.cfg"), (
                "BootStrapperInhibitAll = Enable\r\nBootStrapperForceSelfUpdate = False\r\n"
            ).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            Files.createFile(staged.resolve(".super-installed"));
            Files.move(staged, destination);
        } finally {
            removeTree(staged.toFile());
        }
    }

    private static void downloadWithRetry(String[] component, Path archive) throws Exception {
        try {
            download(component, archive);
        } catch (IOException first) {
            Log.w(TAG, "Retrying " + component[0], first);
            download(component, archive);
        }
    }

    private static void download(String[] component, Path archive) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(CDN + component[0]).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept-Encoding", "identity");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long size = Long.parseLong(component[1]);
        int status = connection.getResponseCode();
        if (status != HttpURLConnection.HTTP_OK) {
            connection.disconnect();
            throw new IOException("Valve returned HTTP " + status + ".");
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
        if (!component[2].contentEquals(actual)) throw new IOException("Download checksum mismatch.");
    }

    private static void extract(Path archive, Path destination) throws IOException {
        // Valve prefixes these signed packages with a 20-byte header. Read ZIP entries
        // sequentially past it and normalize Windows paths before creating files.
        try (DataInputStream raw = new DataInputStream(Files.newInputStream(archive))) {
            raw.readFully(new byte[20]);
            try (ZipInputStream zip = new ZipInputStream(raw)) {
                ZipEntry entry = zip.getNextEntry();
                if (entry == null) throw new IOException("No ZIP entries in the Valve package.");
                while (entry != null) {
                    String name = entry.getName().replace((char) 92, '/');
                    Path target = destination.resolve(name).normalize();
                    if (!target.startsWith(destination) || target.equals(destination)) {
                        throw new IOException("Invalid archive path.");
                    }
                    if (entry.isDirectory() || name.endsWith("/")) {
                        Files.createDirectories(target);
                    } else {
                        Files.createDirectories(target.getParent());
                        Files.copy(zip, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                    zip.closeEntry();
                    entry = zip.getNextEntry();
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
