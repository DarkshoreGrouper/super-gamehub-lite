#!/usr/bin/env python3
"""Inject diagnostics into the decoded baseline without changing register allocation."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
owner = 'Lcom/xj/winemu/sidebar/SuperSteamTrace;'
def invoke(reg, name, typ='Ljava/lang/Object;'):
    return '    invoke-static/range {' + reg + ' .. ' + reg + '}, ' + owner + '->' + name + '(' + typ + ')V\n'

def edit(path, signature, transform):
    p = root / path
    s = p.read_text()
    pattern = r'(?m)^\.method [^\n]*' + re.escape(signature) + r'\n[\s\S]*?^\.end method'
    matches = list(re.finditer(pattern, s))
    if len(matches) != 1:
        raise RuntimeError(f'{path}: expected one {signature}, got {len(matches)}')
    m = matches[0]
    out = transform(m.group())
    if out == m.group():
        raise RuntimeError(f'{path}: no diagnostic hooks for {signature}')
    p.write_text(s[:m.start()] + out + s[m.end():])

def entry(*hooks):
    def transform(s):
        # Insert after register declaration; directives such as .param remain valid.
        return re.sub(r'(?m)^    \.(?:locals|registers) \d+\n', lambda m: m.group() + '\n' + ''.join(hooks), s, count=1)
    return transform

def before_return(name, typ='Ljava/lang/Object;', opcode='return-object'):
    return lambda s: re.sub(r'(?m)^    ' + opcode + r' ([vp]\d+)\s*$', lambda m: invoke(m[1], name, typ) + m.group(), s)

def after_result(target, name, typ='Ljava/lang/Object;', opcode='move-result-object'):
    def transform(s):
        pattern = r'(?m)^    invoke-[^\n]*' + re.escape(target) + r'[^\n]*\n(?:[ \t]*\n)*    ' + opcode + r' ([vp]\d+)\n'
        return re.sub(pattern, lambda m: m.group() + '\n' + invoke(m[1], name, typ), s)
    return transform

base='smali_classes5/com/xj/'
edit(base+'module/steam/game/SteamFamilyLibrary.smali',
     'toSteamGame(Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;)Lcom/xj/steam/api/bean/SteamGame;',
     before_return('family'))
vm=base+'landscape/launcher/vm/GameDetailVM.smali'
edit(vm,'y(IILjava/lang/String;Ljava/lang/String;Ljava/lang/String;ILjava/lang/String;Ljava/lang/String;)V',
     entry(invoke('p1','detailId','I'),invoke('p2','detailId','I'),invoke('p3','detailString')))
edit(vm,'z(Lcom/xj/landscape/launcher/vm/GameDetailVM;Ljava/lang/String;Lcom/xj/common/data/gameinfo/GameDetailEntity;)Lkotlin/Unit;',
     entry(invoke('p1','detailString'),invoke('p2','detailResult')))
edit(vm,'A(Lcom/xj/landscape/launcher/vm/GameDetailVM;Ljava/lang/String;Ljava/lang/String;Lcom/xj/common/data/gameinfo/GameDetailEntity;)Lkotlin/Unit;',
     entry(invoke('p1','detailString'),invoke('p3','detailResult')))
repo=base+'landscape/launcher/data/repository/GameDetailRepository.smali'
edit(repo,'e(Lcom/drake/net/scope/AndroidScope;Ljava/lang/Throwable;)Lkotlin/Unit;',entry(invoke('p1','detailFailure')))
# Repository/VM coroutine resumes include null, parsed entity or Kotlin failure wrapper.
for p in sorted((root/base/'landscape/launcher').rglob('*fetchGameDetailInfo*.smali')):
    if not (p.name.startswith('GameDetailRepository$') or p.name.startswith('GameDetailVM$')):
        continue
    if 'invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;' in p.read_text():
        edit(str(p.relative_to(root)), 'invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;', entry(invoke('p1','detailResult')))
glide='smali_classes2/com/bumptech/glide/load/data/HttpUrlFetcher.smali'
edit(glide,'loadDataWithRedirects(Ljava/net/URL;ILjava/net/URL;Ljava/util/Map;)Ljava/io/InputStream;',entry(invoke('p1','image')))
edit(glide,'getHttpStatusCodeOrInvalid(Ljava/net/HttpURLConnection;)I',before_return('imageStatus','I','return'))
edit('smali_classes2/com/bumptech/glide/request/SingleRequest.smali',
     'onLoadFailed(Lcom/bumptech/glide/load/engine/GlideException;I)V',entry(invoke('p1','imageError')))
ok='smali_classes6/okhttp3/internal/connection/RealCall.smali'
edit(ok,'getResponseWithInterceptorChain$okhttp()Lokhttp3/Response;',
     lambda s: before_return('response')(entry(invoke('p0','request'))(s)))
# Hook the actual launcher and detail activities, not the separate Steam fragment.
# A decor child survives content layout updates without reparenting fragment views.
for path in (
    base+'landscape/launcher/ui/main/LandscapeLauncherMainActivity.smali',
    base+'landscape/launcher/ui/gamedetail/GameDetailActivity.smali',
):
    p = root / path
    s = p.read_text()
    signature = 'onPostResume()V'
    if re.search(r'(?m)^\.method [^\n]*onPostResume\(\)V$', s):
        edit(path,signature,lambda s: re.sub(r'(?m)^    return-void$',lambda m: invoke('p0','attachDebug') + m.group(),s))
    else:
        superclass = re.search(r'(?m)^\.super (L[^;]+;)$',s)[1]
        s += '\n.method public onPostResume()V\n    .locals 0\n\n    invoke-super {p0}, '+superclass+'->onPostResume()V\n\n'+invoke('p0','attachDebug')+'\n    return-void\n.end method\n'
        p.write_text(s)
    assert 'SuperSteamTrace;->attachDebug(Ljava/lang/Object;)V' in p.read_text()

# Layer the official Steam page over its native detail activity. The
# existing activity continues preparing its download and launch controls.
activity = base + 'landscape/launcher/ui/gamedetail/GameDetailActivity.smali'
store = 'Lcom/xj/winemu/sidebar/SuperSteamStore;'
edit(activity, 'onPostResume()V', lambda s: re.sub(
    r'(?m)^    return-void$',
    '    invoke-static/range {p0 .. p0}, ' + store + '->show(Ljava/lang/Object;)V\n\n    return-void',
    s,
))
edit(activity, 'onDestroy()V',
     entry('    invoke-static/range {p0 .. p0}, ' + store + '->close(Ljava/lang/Object;)V\n'))

# The store can load even when the catalog never initializes its header.
# Supply only missing metadata and call the activity's regular Steam launcher.
p = root / activity
entity = 'Lcom/xj/common/data/gameinfo/GameDetailEntity;'
params = 'Lcom/xj/common/data/gameinfo/GameStartupParams;'
detail = 'Lcom/xj/landscape/launcher/ui/gamedetail/GameDetailActivity;'
p.write_text(p.read_text() + f"""
.method public final superLaunchSteamGame(Ljava/lang/String;Ljava/lang/String;)V
    .locals 4

    iget-object v0, p0, {detail}->a:{entity}

    invoke-virtual {{v0}}, {entity}->getName()Ljava/lang/String;
    move-result-object v1
    invoke-static {{v1}}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-eqz v1, :cover
    invoke-virtual {{v0, p1}}, {entity}->setName(Ljava/lang/String;)V

    :cover
    invoke-virtual {{v0}}, {entity}->getCover_image()Ljava/lang/String;
    move-result-object v1
    invoke-static {{v1}}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-eqz v1, :package_name
    invoke-virtual {{v0, p2}}, {entity}->setCover_image(Ljava/lang/String;)V

    :package_name
    invoke-virtual {{v0}}, {entity}->getPackage_str()Ljava/lang/String;
    move-result-object v1
    invoke-static {{v1}}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-eqz v1, :startup
    const-string v1, "com.steam."
    invoke-virtual {{v0}}, {entity}->getSteam_appid()Ljava/lang/String;
    move-result-object v2
    invoke-virtual {{v1, v2}}, Ljava/lang/String;->concat(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v1
    invoke-virtual {{v0, v1}}, {entity}->setPackage_str(Ljava/lang/String;)V

    :startup
    const/16 v1, 0x57f
    invoke-virtual {{v0}}, {entity}->getCurStartupParams(){params}
    move-result-object v2
    if-eqz v2, :default_startup
    invoke-virtual {{v2}}, {params}->getStart_type()I
    move-result v3
    if-eq v3, v1, :launch

    :default_startup
    new-instance v2, {params}
    invoke-direct {{v2}}, {params}-><init>()V
    invoke-virtual {{v2, v1}}, {params}->setStart_type(I)V
    invoke-virtual {{v0, v2}}, {entity}->setCurStartupParams({params})V

    :launch
    invoke-virtual {{v0, v1}}, {entity}->setCurrentOpenType(I)V
    invoke-virtual {{p0}}, {detail}->o3()V
    return-void
.end method
""")

config = 'Lcom/xj/launch/strategy/api/LauncherConfig;'
game_info = 'Lcom/xj/common/data/gameinfo/LauncherGameInfo;'
download_dialog = 'Lcom/xj/common/dialog/DownloadGameSizeInfoDialog'
steam_service = 'Lcom/xj/common/service/ISteamGameService'
download_manager = 'Lcom/xj/standalone/steam/core/SteamDownloadManager;'
callback = 'Lcom/xj/landscape/launcher/launcher/strategy/f;'

# Keep the launch strategy for catalog and existing installations. For a new
# Steam Store install, use the original size dialog and its confirmation handler.
launch_call = (
    '    invoke-virtual {v2, v1}, Lcom/xj/landscape/launcher/launcher/AppLauncher;'
    f'->k({config})Lcom/xj/launch/strategy/api/LaunchResult;'
)
def open_catalogless_install(s):
    if s.count(launch_call) != 1:
        raise RuntimeError('Steam detail launch call changed')
    return s.replace(launch_call, f"""    invoke-direct {{v0, v1}}, {detail}->superShowSteamDownload({config})Z
    move-result v3
    if-eqz v3, :super_standard_launch
    const/4 v2, 0x0
    goto :cond_b

    :super_standard_launch
{launch_call}""")

edit(activity, 'o3()V', open_catalogless_install)
edit(activity, f'p3({detail}ZLjava/lang/String;)Lkotlin/Unit;',
     entry(f'    invoke-static/range {{p0 .. p2}}, {store}->downloadResult(Ljava/lang/Object;ZLjava/lang/Object;)V\n'))

p.write_text(p.read_text() + f"""
.method private superShowSteamDownload({config})Z
    .locals 7

    invoke-static {{p0}}, {store}->isOpen(Ljava/lang/Object;)Z
    move-result v0
    if-eqz v0, :standard

    invoke-virtual {{p1}}, {config}->f(){game_info}
    move-result-object v6
    invoke-virtual {{v6}}, {game_info}->getId()I
    move-result v0
    if-gtz v0, :standard

    iget-object v0, p0, {detail}->a:{entity}
    invoke-virtual {{v0}}, {entity}->getFilePath()Ljava/lang/String;
    move-result-object v1
    invoke-static {{v1}}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-eqz v1, :standard

    invoke-virtual {{v0}}, {entity}->getSteamAppIdInt()I
    move-result v4
    if-lez v4, :standard

    sget-object v0, {steam_service};->a:{steam_service}$Companion;
    invoke-virtual {{v0}}, {steam_service}$Companion;->a(){steam_service};
    move-result-object v0
    if-eqz v0, :standard
    invoke-interface {{v0}}, {steam_service};->l()Z
    move-result v0
    if-eqz v0, :standard

    sget-object v0, {download_manager}->a:{download_manager}
    invoke-virtual {{v0, v4}}, {download_manager}->t0(I)Z
    move-result v1
    if-nez v1, :standard
    invoke-virtual {{v0, v4}}, {download_manager}->v0(I)Z
    move-result v1
    if-nez v1, :standard

    new-instance v5, {callback}
    invoke-direct {{v5, v4, v6, p1}}, {callback}-><init>(I{game_info}{config})V
    invoke-virtual {{v6}}, {game_info}->getCoverImage()Ljava/lang/String;
    move-result-object v2
    invoke-virtual {{v6}}, {game_info}->getName()Ljava/lang/String;
    move-result-object v3
    sget-object v0, {download_dialog};->m:{download_dialog}$Companion;
    move-object v1, p0
    invoke-virtual/range {{v0 .. v5}}, {download_dialog}$Companion;->a(Landroidx/fragment/app/FragmentActivity;Ljava/lang/String;Ljava/lang/String;ILkotlin/jvm/functions/Function1;)V
    invoke-static {{v4}}, {owner}->storeDownloadDialog(I)V
    const/4 v0, 0x1
    return v0

    :standard
    const/4 v0, 0x0
    return v0
.end method
""")

# Preserve Glide's native redirect handling and retry only its 404 exception.
p=root/glide
s=p.read_text()
sig='loadDataWithRedirects(Ljava/net/URL;ILjava/net/URL;Ljava/util/Map;)Ljava/io/InputStream;'
pattern=r'(?m)^(\.method [^\n]*?)'+re.escape(sig)+r'$'
m=re.search(pattern,s)
if not m: raise RuntimeError('Glide image method missing')
s=s[:m.start()]+m.group().replace('loadDataWithRedirects','superOriginalLoadDataWithRedirects')+s[m.end():]
s+='''
.method private loadDataWithRedirects(Ljava/net/URL;ILjava/net/URL;Ljava/util/Map;)Ljava/io/InputStream;
    .locals 2
    :try_start_super
    invoke-direct/range {p0 .. p4}, Lcom/bumptech/glide/load/data/HttpUrlFetcher;->superOriginalLoadDataWithRedirects(Ljava/net/URL;ILjava/net/URL;Ljava/util/Map;)Ljava/io/InputStream;
    move-result-object v0
    :try_end_super
    return-object v0
    .catch Lcom/bumptech/glide/load/HttpException; {:try_start_super .. :try_end_super} :catch_super
    :catch_super
    move-exception v0
    invoke-virtual {v0}, Lcom/bumptech/glide/load/HttpException;->getStatusCode()I
    move-result v1
    const/16 p2, 0x194
    if-ne v1, p2, :throw_super
    invoke-static {p1}, Lcom/xj/winemu/sidebar/SuperSteamTrace;->fallbackImage(Ljava/net/URL;)Ljava/net/URL;
    move-result-object v1
    if-eqz v1, :throw_super
    invoke-virtual {p0}, Lcom/bumptech/glide/load/data/HttpUrlFetcher;->cleanup()V
    move-object p1, v1
    const/4 p2, 0x0
    const/4 p3, 0x0
    invoke-direct/range {p0 .. p4}, Lcom/bumptech/glide/load/data/HttpUrlFetcher;->superOriginalLoadDataWithRedirects(Ljava/net/URL;ILjava/net/URL;Ljava/util/Map;)Ljava/io/InputStream;
    move-result-object v0
    return-object v0
    :throw_super
    throw v0
.end method
'''
p.write_text(s)
print('Installed Steam launcher diagnostic hooks')
