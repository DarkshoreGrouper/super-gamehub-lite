#!/usr/bin/env python3
"""Connect the existing Steam downloader to the download foreground service."""

from pathlib import Path
import re
import sys

SERVICE = "Lcom/xj/winemu/sidebar/SuperSteamDownloadService;"
ENTITY = "Lcom/xj/standalone/steam/data/bean/SteamModuleDownloadEntity;"


def replace_once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise ValueError(f"Expected exactly one match for {anchor!r}")
    return text.replace(anchor, replacement, 1)


def patch(root):
    manifest = root / "AndroidManifest.xml"
    text = manifest.read_text()
    permission = '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>'
    text = replace_once(text, permission, permission + '\n'
        '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC"/>')
    steam = '        <service android:exported="true" android:name="com.xj.module.steam.SteamService"/>'
    text = replace_once(text, steam,
        steam.replace('android:exported="true"', 'android:exported="true" android:foregroundServiceType="specialUse"')
        + '\n        <service android:exported="false" android:foregroundServiceType="dataSync"'
        ' android:name="com.xj.winemu.sidebar.SuperSteamDownloadService"/>')
    manifest.write_text(text)

    manager = root / "smali_classes5/com/xj/standalone/steam/core/SteamDownloadManager.smali"
    text = manager.read_text()
    signature = ".method public final K0(I)V\n"
    before, method = text.split(signature, 1)
    body, after = method.split(".end method", 1)
    begin = """    :cond_0
    invoke-virtual {v0}, Lcom/xj/standalone/steam/core/DownloadingTracker;->b()"""
    body = replace_once(body, begin, f"""    :cond_0
    invoke-static {{}}, Lcom/blankj/utilcode/util/Utils;->a()Landroid/app/Application;
    move-result-object v1
    invoke-static {{v1, p1}}, {SERVICE}->track(Landroid/content/Context;I)V

    invoke-static {{}}, Lcom/blankj/utilcode/util/ActivityUtils;->j()Landroid/app/Activity;
    move-result-object v1
    invoke-static {{v1}}, {SERVICE}->requestNotifications(Landroid/app/Activity;)V

    invoke-virtual {{v0}}, Lcom/xj/standalone/steam/core/DownloadingTracker;->b()""")
    text = before + signature + body + ".end method" + after
    # On foreground entry the stock client computes whether the task is active, but
    # restarts it anyway. Only let this path resume a task whose coroutine stopped.
    text = replace_once(text, '''    xor-int/lit8 v3, v3, 0x1

    new-instance v4, Ljava/lang/StringBuilder;''', '''    xor-int/lit8 v3, v3, 0x1

    if-nez v2, :cond_1

    new-instance v4, Ljava/lang/StringBuilder;''')
    manager.write_text(text)

    # Keep the saved byte count visible until the downloader reports verified
    # bytes from its existing on-disk chunk scan.
    start_task = manager.with_name("SteamDownloadManager$startDownload$job$1.smali")
    text = start_task.read_text()
    text = replace_once(text, '''    const-wide/16 v8, 0x0

    invoke-virtual {v0, v8, v9}, Lcom/xj/standalone/steam/data/bean/SteamModuleDownloadEntity;->setProgressSize(J)V

''', "")
    start_task.write_text(text)

    download_info = manager.with_name("SteamDownloadInfoHelper.smali")
    text = download_info.read_text()
    text = replace_once(text, '''    const-wide/16 v3, 0x0

    invoke-virtual {v13, v3, v4}, Lcom/xj/standalone/steam/data/bean/SteamModuleDownloadEntity;->setProgressSize(J)V

''', "")
    download_info.write_text(text)

    callback = root / "smali_classes5/com/xj/module/steam/SteamDownloadCallback.smali"
    text = callback.read_text()
    for method, result in (
        ("a", "Download complete"), ("b", "Paused"),
        ("c", "Download failed"), ("d", "Canceled"),
    ):
        extra = "Ljava/lang/Throwable;" if method == "c" else ""
        pattern = rf'(\.method public {method}\({re.escape(ENTITY + extra)}\)V\n    \.locals \d+\n)'
        match, = re.finditer(pattern, text)
        text = text[:match.end()] + f'''
    const-string v0, "{result}"
    invoke-static {{p1, v0}}, {SERVICE}->finished(Ljava/lang/Object;Ljava/lang/String;)V
''' + text[match.end():]
    callback.write_text(text)


if __name__ == "__main__":
    patch(Path(sys.argv[1]))
