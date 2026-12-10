#!/usr/bin/env python3
"""Feed Steam library metadata into GameHub's existing fallback detail flow."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
launcher = 'Lcom/xj/landscape/launcher/'
entity = 'Lcom/xj/common/data/gameinfo/GameDetailEntity;'
manager = 'Lcom/xj/game/SteamGameManager;'
vm = launcher + 'vm/GameDetailVM;'
activity = launcher + 'ui/gamedetail/GameDetailActivity;'
fallback = launcher + 'vm/GameDetailVM$fetchGameDetailInfo$1$1;'
card = launcher + 'ui/steam/game/SteamGamesViewHolder;'
trace = 'Lcom/xj/winemu/sidebar/SuperSteamTrace;'
strings = 'Ljava/lang/String;'


def smali(owner, dex=5):
    return root / f'smali_classes{dex}' / f'{owner[1:-1]}.smali'


def once(source, old, new):
    if source.count(old) != 1:
        raise RuntimeError(f'Expected one Steam detail anchor {old!r}')
    return source.replace(old, new)


def method(owner, signature, transform, dex=5):
    path = smali(owner, dex)
    source = path.read_text()
    match = re.search(r'(?m)^\.method [^\n]*' + re.escape(signature)
                      + r'\n[\s\S]*?^\.end method', source)
    if not match:
        raise RuntimeError(f'Missing Steam detail method {signature}')
    path.write_text(source[:match.start()] + transform(match.group()) + source[match.end():])


def append(owner, code, dex=5):
    path = smali(owner, dex)
    path.write_text(path.read_text() + code)


# Forward the selected card title through the existing animated detail route.
method(card, f'z({card}Lcom/xj/game/entity/SteamGameEntity;Lcom/xj/common/view/focus/focus/view/FocusableLinearLayout;)Lkotlin/Unit;',
       lambda text: once(once(text, '    const/16 v17, 0x3ec0', '    const/16 v17, 0x3cc0'),
                         '    const/4 v12, 0x0',
                         f'    invoke-virtual {{v0}}, {entity}->getName(){strings}\n'
                         '    move-result-object v12'))

# Only supply a fallback for an actual Steam game selected in the library or
# opened from another native entry point that already provides Steam metadata.
load_details = f'    invoke-virtual/range {{v10 .. v18}}, {vm}->y(II{strings}{strings}{strings}I{strings}{strings})V'
method(activity, 'initView(Landroid/os/Bundle;)V',
       lambda text: once(text, load_details, f'''    invoke-virtual {{v10, v14}}, {vm}->superSetSteamTitle({strings})V

{load_details}'''))

path = smali(vm)
source = path.read_text()
path.write_text(once(source, '# instance fields\n', '# instance fields\n\n.field private superSteamTitle:Ljava/lang/String;\n'))

# Extract the existing default Steam startup configuration so the fallback uses
# exactly the same launch mode and settings as a Steam game resolved natively.
startup_signature = f'superSetSteamStartup({entity}){entity}'
startup_block = []


def extract_startup(text):
    anchor = '    :cond_7\n'
    if text.count(anchor) != 1:
        raise RuntimeError('Default Steam startup branch changed')
    before, body = text.split(anchor)
    startup_block.append(body.removesuffix('.end method'))
    return before + anchor + f'''    invoke-static {{v2}}, {manager}->{startup_signature}
    move-result-object v2
    return-object v2
.end method'''


method(manager, f'i({strings}Lkotlin/coroutines/Continuation;)Ljava/lang/Object;', extract_startup, dex=4)
append(manager, f'''
.method public static {startup_signature}
    .locals 30

    move-object/from16 v2, p0
    const-string v6, "getString(...)"
    const-string v7, ""

{startup_block[0]}.end method
''', dex=4)

append(vm, f'''
.method public final superSetSteamTitle({strings})V
    .locals 0

    iput-object p1, p0, {vm}->superSteamTitle:{strings}
    return-void
.end method

.method public final superSteamFallback({strings}){entity}
    .locals 5

    iget-object v0, p0, {vm}->superSteamTitle:{strings}
    invoke-static {{v0}}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    if-nez v1, :missing
    if-eqz p1, :missing

    invoke-static {{p1}}, Lkotlin/text/StringsKt;->q({strings})Ljava/lang/Integer;
    move-result-object v1
    if-eqz v1, :missing
    invoke-virtual {{v1}}, Ljava/lang/Integer;->intValue()I
    move-result v1
    if-lez v1, :missing

    const-string v1, "https://shared.steamstatic.com/store_item_assets/steam/apps/"
    invoke-virtual {{v1, p1}}, Ljava/lang/String;->concat({strings}){strings}
    move-result-object v1
    const-string v2, "/header.jpg"
    invoke-virtual {{v1, v2}}, Ljava/lang/String;->concat({strings}){strings}
    move-result-object v1

    sget-object v2, {manager}->a:{manager}
    invoke-virtual {{v2, v1, p1, v0}}, {manager}->j({strings}{strings}{strings}){entity}
    move-result-object v2

    const-string v3, "com.steam."
    invoke-virtual {{v3, p1}}, Ljava/lang/String;->concat({strings}){strings}
    move-result-object v3
    invoke-virtual {{v2, v3}}, {entity}->setPackage_str({strings})V
    const/4 v3, 0x1
    invoke-virtual {{v2, v3}}, {entity}->setFromSteamLib(Z)V

    invoke-static {{p1}}, {trace}->nativeSteamDetails(Ljava/lang/Object;)V
    invoke-static {{v2}}, {manager}->{startup_signature}
    move-result-object v2
    return-object v2

    :missing
    const/4 v0, 0x0
    return-object v0
.end method
''')

viewmodel = f'    iget-object v0, p0, {fallback}->this$0:{vm}'
method(fallback, 'invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;',
       lambda text: once(text, f'    if-eqz p1, :cond_3\n\n{viewmodel}', f'''{viewmodel}

    if-nez p1, :steam_detail_ready
    iget-object v1, p0, {fallback}->$steamAppId:{strings}
    invoke-virtual {{v0, v1}}, {vm}->superSteamFallback({strings}){entity}
    move-result-object p1
    if-eqz p1, :cond_3

    :steam_detail_ready'''))

method(activity, f'p3({activity}Z{strings})Lkotlin/Unit;',
       lambda text: once(text, '    .locals 6\n', f'''    .locals 6

    invoke-static {{p1, p2}}, {trace}->nativeSteamAction(ZLjava/lang/Object;)V
'''))
launch = launcher + 'launcher/strategy/SteamGameByPcEmuLaunchStrategy$launch$1;'
method(launch, 'invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;',
       lambda text: once(text, '    check-cast v3, Lcom/xj/game/entity/UserSteamGameState;',
                         '    check-cast v3, Lcom/xj/game/entity/UserSteamGameState;\n\n'
                         f'    invoke-static {{v3}}, {trace}->steamInstallState(Ljava/lang/Object;)V'))
