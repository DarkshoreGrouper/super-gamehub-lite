#!/usr/bin/env python3
"""Connect the Steam library view and its existing adapter to the sort controls."""
import re
import sys
from pathlib import Path

activity = 'Lcom/xj/landscape/launcher/ui/steam/SteamHomeView;'
child = 'Lcom/xj/landscape/launcher/ui/main/me/childlist/ChildListView;'
container = 'Lcom/xj/landscape/launcher/ui/main/me/MyContainerView;'
controls = 'Lcom/xj/winemu/sidebar/SuperSteamLibrarySort;'
steam_api = 'Lcom/xj/standalone/steam/SteamAPI;'
path = Path(sys.argv[1]) / ('smali_classes5/' + activity[1:-1] + '.smali')
source = path.read_text()


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError(f'Steam library patch expected one occurrence of {old!r}')
    return text.replace(old, new)


def method(signature, transform):
    global source
    match = re.search(r'(?m)^\.method [^\n]*' + re.escape(signature)
                      + r'\n[\s\S]*?^\.end method', source)
    if not match:
        raise RuntimeError(f'Missing Steam library method {signature}')
    source = source[:match.start()] + transform(match.group()) + source[match.end():]


def sort_games(text):
    field = f'    iget-object v1, p0, {activity}->f:Ljava/util/List;'
    return replace_once(text, field, field + f"""

    invoke-direct {{p0, v1}}, {activity}->superSortSteamGames(Ljava/util/List;)Ljava/util/List;
    move-result-object v1
    iput-object v1, p0, {activity}->f:Ljava/util/List;""")


method('u()V', lambda text: replace_once(
    sort_games(text), '    :cond_2\n    const-string v1, ""',
    f'    :cond_2\n    invoke-static {{p0}}, {controls}->hide(Ljava/lang/Object;)V\n'
    '    const-string v1, ""',
))
method('f()V', lambda text: replace_once(
    text, f'    invoke-super {{p0}}, {child}->f()V',
    f'    invoke-super {{p0}}, {child}->f()V\n'
    f'    invoke-static {{p0}}, {controls}->hide(Ljava/lang/Object;)V',
))

# The download event can move a game and then restore focus to it. Use its
# position after sorting, since the existing move target can now differ.
method(f'o({container}Lcom/xj/common/download/bean/CommonDownloadTask;)V', lambda text: replace_once(
    text, f'    invoke-virtual {{p0}}, {activity}->u()V',
    f'''    invoke-virtual {{p0}}, {activity}->u()V

    iget-object v5, p0, {activity}->f:Ljava/util/List;
    invoke-interface {{v5, v3}}, Ljava/util/List;->indexOf(Ljava/lang/Object;)I
    move-result v5
    if-ltz v5, :goto_6''',
))

source += f"""
.method public h()V
    .locals 0

    invoke-super {{p0}}, {child}->h()V
    invoke-static {{p0}}, {controls}->hide(Ljava/lang/Object;)V
    return-void
.end method

.method public i()V
    .locals 0

    invoke-super {{p0}}, {child}->i()V
    invoke-virtual {{p0}}, {activity}->u()V
    return-void
.end method

.method private superSortSteamGames(Ljava/util/List;)Ljava/util/List;
    .locals 2

    iget-boolean v0, p0, {child}->b:Z
    if-eqz v0, :inactive
    iget-boolean v0, p0, {child}->c:Z
    if-eqz v0, :inactive

    iget-object v0, p0, {child}->a:{container}
    sget-object v1, {steam_api}->a:{steam_api}
    invoke-virtual {{v1}}, {steam_api}->N()Ljava/lang/Long;
    move-result-object v1
    invoke-static {{p0, v0, p1, v1}}, {controls}->sort(Ljava/lang/Object;Landroid/view/View;Ljava/util/List;Ljava/lang/Long;)Ljava/util/List;
    move-result-object p1

    :inactive
    return-object p1
.end method
"""
path.write_text(source)
