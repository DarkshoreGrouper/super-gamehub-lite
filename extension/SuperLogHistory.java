package com.xj.winemu.sidebar;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Queue;

/** The live HTTP history and a bounded copy shared by the launcher and Wine processes. */
public final class SuperLogHistory {
    private static final String TAG = "SuperLogHistory";
    private static final int SEGMENT_BYTES = 256 * 1024;
    private static Queue<String> active;
    private static Path directory;
    private static boolean firstEntry;

    private SuperLogHistory() {}

    public static synchronized void attach(Queue<String> entries, Context context) {
        active = entries;
        directory = logDirectory(context);
        firstEntry = true;
    }

    public static synchronized void detach(Queue<String> entries) {
        if (active == entries) {
            active = null;
            directory = null;
        }
    }

    public static synchronized void record(Queue<String> entries, String line) {
        if (active != entries || directory == null) return;
        Path current = directory.resolve("current.txt");
        Path previous = directory.resolve("previous.txt");
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        if (bytes.length > SEGMENT_BYTES) {
            bytes = "[Oversized WinEmu log entry omitted]\n".getBytes(StandardCharsets.UTF_8);
        }
        try {
            Files.createDirectories(directory);
            try (RandomAccessFile lockFile = new RandomAccessFile(directory.resolve("lock").toFile(), "rw");
                 FileLock ignored = lockFile.getChannel().lock()) {
                if (firstEntry) {
                    Files.deleteIfExists(previous);
                    Files.deleteIfExists(current);
                } else if (Files.exists(current) && Files.size(current) + bytes.length > SEGMENT_BYTES) {
                    Files.move(current, previous, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
                }
                // File writes are unbuffered so process death does not discard recent lines.
                try (RandomAccessFile output = new RandomAccessFile(current.toFile(), "rw")) {
                    output.seek(output.length());
                    output.write(bytes);
                }
                firstEntry = false;
            }
        } catch (IOException error) {
            Log.w(TAG, "Unable to retain the WinEmu log", error);
            directory = null;
        }
    }

    public static synchronized void note(String message) {
        Log.i(TAG, message);
        if (active == null) return;
        String time = new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date());
        String line = "[" + time + "] " + message;
        active.offer(line);
        record(active, line);
    }

    public static void steamStatus(int appId, String event) {
        if (event != null && event.matches("[a-z0-9_]{1,48}")) {
            note("SteamAgent app=" + appId + " event=" + event);
        }
    }

    public static void steamLaunch(int appId, String directory, String clientDirectory) {
        boolean present = directory != null && !directory.isEmpty() && new File(directory).isDirectory();
        File library = new File(clientDirectory, "steamapps");
        boolean manifestPresent = new File(library, "appmanifest_" + appId + ".acf").isFile();
        note("Starting SteamAgent app=" + appId + " game directory present=" + present
            + " library manifest present=" + manifestPresent);
    }

    static synchronized String retained(Context context) {
        Path folder = logDirectory(context);
        if (!Files.isDirectory(folder)) return null;
        try (RandomAccessFile lockFile = new RandomAccessFile(folder.resolve("lock").toFile(), "rw");
             FileLock ignored = lockFile.getChannel().lock()) {
            return read(folder.resolve("previous.txt")) + read(folder.resolve("current.txt"));
        } catch (IOException error) {
            Log.w(TAG, "Unable to read the retained WinEmu log", error);
            return null;
        }
    }

    static synchronized boolean clearRetained(Context context) {
        Path folder = logDirectory(context);
        if (!Files.isDirectory(folder)) return true;
        try (RandomAccessFile lockFile = new RandomAccessFile(folder.resolve("lock").toFile(), "rw");
             FileLock ignored = lockFile.getChannel().lock()) {
            Files.deleteIfExists(folder.resolve("previous.txt"));
            Files.deleteIfExists(folder.resolve("current.txt"));
            if (active != null) active.clear();
            return true;
        } catch (IOException error) {
            Log.w(TAG, "Unable to clear the retained WinEmu log", error);
            return false;
        }
    }

    private static Path logDirectory(Context context) {
        return new File(context.getFilesDir(), "super-winemu-log").toPath();
    }

    private static String read(Path segment) throws IOException {
        return Files.exists(segment) ? new String(Files.readAllBytes(segment), StandardCharsets.UTF_8) : "";
    }

    /** Null means the server is unavailable. An empty string means it has no entries yet. */
    static synchronized String snapshot() {
        if (active == null) return null;
        return String.join("\n", active.toArray(new String[0]));
    }
}
