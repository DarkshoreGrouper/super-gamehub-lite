#!/usr/bin/env python3
"""Preserve native Steam library identity and recover empty download records."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
table = 'Lcom/xj/common/data/table/GameLibraryTable;'
entity = 'Lcom/xj/common/data/gameinfo/GameDetailEntity;'
record = 'Lcom/xj/winemu/sidebar/SuperSteamLibraryRecord;'
activity = 'Lcom/xj/landscape/launcher/ui/gamedetail/GameDetailActivity;'
repository = 'Lcom/xj/game/repository/GameLibraryRepository;'
viewmodel = 'Lcom/xj/landscape/launcher/vm/GameDetailVM;'
helper = 'Lcom/xj/common/utils/GameLibraryTableHelper'
uninstall = 'Lcom/xj/game/UninstallGameHelper$uninstallGame$2;'
string = 'Ljava/lang/String;'
continuation = 'Lkotlin/coroutines/Continuation;'
result = 'Ljava/lang/Object;'


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError(f'Expected one Steam library record anchor {old!r}')
    return text.replace(old, new, 1)


def patch(owner, signature, transform, dex=4):
    path = root / f'smali_classes{dex}' / f'{owner[1:-1]}.smali'
    source = path.read_text()
    match = re.search(r'(?m)^\.method [^\n]*' + re.escape(signature)
                      + r'\n[\s\S]*?^\.end method', source)
    if not match:
        raise RuntimeError(f'Missing Steam library record method {owner}->{signature}')
    path.write_text(source[:match.start()] + transform(match.group()) + source[match.end():])


def recover_row(text, register, after=''):
    anchor = f'    check-cast {register}, {table}\n'
    injected = f'\n    invoke-static {{{register}}}, {record}->repair({result})V\n'
    return once(text, anchor + after, anchor + injected + after)


def save_steam_record(text):
    # The decorated detail entity carries the same IDs as the row written by
    # addGameFromLibrary and is present even when the GameHub catalog misses.
    start = text.index(f'    if-ne p3, v2, :cond_9\n')
    start = text.index('\n\n', start) + 2
    end = text.index('    sget-object v2, Lcom/xj/adb/wifiui/http/GsonConverter;', start)
    return text[:start] + f'''    iget-object p3, p0, {activity}->a:{entity}

    invoke-static {{p3}}, {record}->prepareForSave({result})V

''' + text[end:]


patch(activity, 'T3(ZZZ)V', save_steam_record, dex=5)


def stable_fallback_id(text):
    anchor = f'    move-result-object v2\n\n    const-string v3, "com.steam."'
    return once(text, anchor, f'''    move-result-object v2

    invoke-static {{p1}}, {record}->localId({string}){string}
    move-result-object v3
    invoke-virtual {{v2, v3}}, {entity}->setLocalGameId({string})V

    const-string v3, "com.steam."''')


patch(viewmodel, f'superSteamFallback({string}){entity}', stable_fallback_id, dex=5)

patch(helper + '$subjectAllGamesFromLibrary$$inlined$map$1$2;',
      f'emit({result}{continuation}){result}', lambda text: recover_row(text, 'v4'))
patch(helper + '$removeFromGameLibById$2;', f'invokeSuspend({result}){result}',
      lambda text: recover_row(text, 'v7'))

for name, register, null_label in [('m', 'v1', 'cond_9'), ('n', 'v5', 'cond_b')]:
    patch(repository, f'{name}({continuation}){result}',
          lambda text: once(recover_row(text, register, '\n    sget-object '), f'    if-eqz v4, :{null_label}',
                            '    if-eqz v4, :goto_3'))


patch(repository, f't({string}{continuation}){result}', lambda text: recover_row(text, 'v1'))


def use_installed_steam_entity(text):
    # A newly recovered row may still be awaiting its Room write. The native
    # source check and uninstall still run with the verified Steam App ID.
    anchor = f'    :goto_2\n    check-cast v4, {entity}\n'
    return once(text, anchor, anchor + f'''
    if-nez v4, :steam_entity_ready

    invoke-static {{v5}}, {record}->installedEntity({string}){result}
    move-result-object v4
    check-cast v4, {entity}

    :steam_entity_ready
''')


patch(uninstall, f'invokeSuspend({result}){result}', use_installed_steam_entity)
