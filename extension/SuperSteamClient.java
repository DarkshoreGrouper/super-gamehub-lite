package com.xj.winemu.sidebar;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.Gravity;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Optional Valve client for the per-game Steam Client Version picker. */
public final class SuperSteamClient {
    private static final String TAG = "SuperSteamClient";
    private static final String NAME = "Valve Steam (SteamClient023)";
    private static final String BUILD = "1794536281";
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

    private static File directory() {
        try {
            // Use the stock component directory so Wine can map the drive and create links.
            Class<?> type = Class.forName("com.winemu.openapi.WinAPI");
            Object companion = type.getField("f").get(null);
            Object api = companion.getClass().getMethod("a").invoke(companion);
            File components = (File) type.getMethod("c").invoke(api);
            return new File(components, "super-steam-" + BUILD);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w(TAG, "Component directory unavailable", error);
            return null;
        }
    }

    private static boolean ready(File path) {
        return path != null && new File(path, "steam.exe").isFile()
            && new File(path, "steamclient64.dll").isFile()
            && new File(path, ".super-installed").isFile();
    }

    public static String selectedPath(Context context, String gameId) {
        if (!selection(context, gameId).isFile()) return null;
        File path = directory();
        return ready(path) ? path.getAbsolutePath() : null;
    }

    public static String selectedName(Context context, String gameId, String original) {
        return selectedPath(context, gameId) == null ? original : NAME;
    }

    public static void selectStock(Context context, String gameId) {
        File saved = selection(context, gameId);
        if (saved.isFile() && !saved.delete()) Log.w(TAG, "Could not clear Steam client selection");
    }

    public static void addPickerChoice(Dialog dialog, String gameId) {
        Context context = dialog.getContext();
        int id = context.getResources().getIdentifier("flContainer", "id", context.getPackageName());
        View existing = dialog.findViewById(id);
        if (existing == null || !(existing.getParent() instanceof FrameLayout)) return;

        FrameLayout root = (FrameLayout) existing.getParent();
        int index = root.indexOfChild(existing);
        root.removeViewAt(index);
        existing.setTranslationX(0);
        existing.setTranslationY(0);
        LinearLayout options = new LinearLayout(context);
        options.setOrientation(LinearLayout.VERTICAL);
        options.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(options, index, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        boolean selected = selectedPath(context, gameId) != null;
        Button choice = SuperControls.action(context,
            selected ? NAME + "  ✓" : NAME, selected);
        options.addView(choice, new LinearLayout.LayoutParams(-1, -2));
        options.addView(existing, new LinearLayout.LayoutParams(-2, -2));
        choice.setOnClickListener(view -> {
            if (!ready(directory())) {
                new android.app.AlertDialog.Builder(context)
                    .setTitle(NAME)
                    .setMessage("Download about 362 MB from Valve to use this client.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Download", (prompt, which) -> activate(dialog, gameId, choice))
                    .show();
            } else {
                activate(dialog, gameId, choice);
            }
        });
    }

    private static void activate(Dialog dialog, String gameId, Button choice) {
        Context context = dialog.getContext();
        prepare(context, choice::setText, () -> {
            if (!dialog.isShowing()) return;
            try {
                selection(context, gameId).createNewFile();
            } catch (IOException error) {
                Log.w(TAG, "Could not save Steam client selection", error);
                choice.setText("Could not save selection. Tap to retry.");
                return;
            }
            dialog.dismiss();
            Toast.makeText(context, NAME + " selected", Toast.LENGTH_SHORT).show();
            Context current = context;
            while (current instanceof ContextWrapper && !(current instanceof Activity)) {
                current = ((ContextWrapper) current).getBaseContext();
            }
            if (current instanceof Activity && !((Activity) current).isFinishing()) {
                ((Activity) current).recreate();
            }
        });
    }

    private static synchronized void prepare(Context context, Consumer<String> update,
                                             Runnable installed) {
        if (installing) {
            update.accept("The test client is already downloading.");
            return;
        }
        File destination = directory();
        if (destination == null) {
            update.accept("Component storage is unavailable.");
            return;
        }
        if (ready(destination)) {
            installed.run();
            return;
        }
        installing = true;
        Handler main = new Handler(Looper.getMainLooper());
        INSTALLER.execute(() -> {
            try {
                install(destination.toPath(),
                    progress -> main.post(() -> update.accept(progress)));
                main.post(installed);
            } catch (Exception error) {
                Log.w(TAG, "Steam client installation failed", error);
                main.post(() -> update.accept("Installation failed. Tap to retry."));
            } finally {
                synchronized (SuperSteamClient.class) {
                    installing = false;
                }
            }
        });
    }

    private static void install(Path destination, Consumer<String> update) throws Exception {
        Path staged = Files.createTempDirectory(destination.getParent(), "steam-install-");
        try {
            for (int index = 0; index < PACKAGES.length; index++) {
                update.accept("Installing Steam client (" + (index + 1) + "/" + PACKAGES.length + ")…");
                String[] component = PACKAGES[index];
                Path archive = Files.createTempFile(staged.getParent(), "steam-package-", ".zip");
                try {
                    download(component, archive);
                    extract(archive, staged);
                } finally {
                    Files.deleteIfExists(archive);
                }
            }
            if (!Files.isRegularFile(staged.resolve("steam.exe"))
                    || !Files.isRegularFile(staged.resolve("steamclient64.dll"))) {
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

    private static void download(String[] component, Path archive) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(CDN + component[0]).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);
        MessageDigest hash = MessageDigest.getInstance("SHA-256");
        long size = Long.parseLong(component[1]);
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
        // Valve appends package metadata to some ZIPs. The ZIP central directory is authoritative.
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                Path target = destination.resolve(entry.getName()).normalize();
                if (!target.startsWith(destination) || target.equals(destination)) {
                    throw new IOException("Invalid archive path.");
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (InputStream in = zip.getInputStream(entry)) {
                    Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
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
