#!/usr/bin/env python3
"""Recover unreadable cached Steam manifests through the existing CDN path."""

from pathlib import Path
import re
import sys

ROOT = Path(sys.argv[1]) / "smali_classes5/com/xj/standalone/steam"
FETCHER = "Lcom/xj/standalone/steam/core/fetcher/DepotManifestFetcher;"
MANIFEST = "Lin/dragonbra/javasteam/types/DepotManifest;"
COMPANION = "Lin/dragonbra/javasteam/types/DepotManifest$Companion;"
LOAD = f"superLoadCachedManifest(Ljava/io/File;){MANIFEST}"


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError(f"Expected one manifest patch anchor: {old}")
    return text.replace(old, new, 1)


path = ROOT / "core/fetcher/DepotManifestFetcher.smali"
source = path.read_text()
for file, exists, result, success in (
    ("v7", "v6", "v0", "    move-object v6, v3"),
    ("v12", "v3", "v1", "    goto/16 :goto_3"),
):
    start = f"    invoke-virtual {{{file}}}, Ljava/io/File;->exists()Z"
    pattern = re.escape(start) + r"[\s\S]*?" + re.escape(success)
    match, = re.finditer(pattern, source)
    block = match.group()
    if f"->loadFromFile(Ljava/lang/String;){MANIFEST}" not in block:
        raise ValueError("Missing Steam manifest cache reader")
    source = source[:match.start()] + f'''    invoke-static {{{file}}}, {FETCHER}->{LOAD}
    move-result-object {exists}
    if-eqz {exists}, :cond_3
    move-object {result}, {exists}

{success}''' + source[match.end():]

path.write_text(source + f'''
.method private static {LOAD}
    .locals 2

    invoke-virtual {{p0}}, Ljava/io/File;->isFile()Z
    move-result v0
    if-eqz v0, :missing

    :try_start
    sget-object v0, {MANIFEST}->Companion:{COMPANION}
    invoke-virtual {{p0}}, Ljava/io/File;->getPath()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {{v0, v1}}, {COMPANION}->loadFromFile(Ljava/lang/String;){MANIFEST}
    move-result-object v0
    :try_end
    .catch Ljava/io/IOException; {{:try_start .. :try_end}} :invalid
    .catch Ljava/util/NoSuchElementException; {{:try_start .. :try_end}} :invalid
    .catch Ljava/lang/IllegalArgumentException; {{:try_start .. :try_end}} :invalid
    return-object v0

    :invalid
    move-exception v0
    const-string v0, "SuperSteamDownload"
    const-string v1, "Cached Steam depot manifest is unreadable. Fetching from Steam again."
    invoke-static {{v0, v1}}, Landroid/util/Log;->w(Ljava/lang/String;Ljava/lang/String;)I

    :missing
    const/4 v0, 0x0
    return-object v0
.end method
''')

path = ROOT / "data/bean/DepotInfo.smali"
source = path.read_text()
path.write_text(replace_once(source, '''    iget-object v4, p0, Lcom/xj/standalone/steam/data/bean/DepotInfo;->depotKey:[B

    invoke-static {v4}, Ljava/util/Arrays;->toString([B)Ljava/lang/String;

    move-result-object v4''', '    const-string v4, "[hidden]"'))
