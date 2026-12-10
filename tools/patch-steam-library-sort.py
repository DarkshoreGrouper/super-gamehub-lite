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
steam_user = 'Lcom/xj/standalone/steam/data/db/tables/SteamUserTable;'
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
    .locals 4

    iget-boolean v0, p0, {child}->b:Z
    if-eqz v0, :inactive
    iget-boolean v0, p0, {child}->c:Z
    if-eqz v0, :inactive

    iget-object v0, p0, {child}->a:{container}
    const/4 v1, 0x0
    sget-object v2, {steam_api}->b:{steam_user}
    if-eqz v2, :sort
    invoke-virtual {{v2}}, {steam_user}->o()J
    move-result-wide v2
    invoke-static {{v2, v3}}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v1

    :sort
    invoke-static {{p0, v0, p1, v1}}, {controls}->sort(Ljava/lang/Object;Landroid/view/View;Ljava/util/List;Ljava/lang/Long;)Ljava/util/List;
    move-result-object p1

    :inactive
    return-object p1
.end method
"""
path.write_text(source)

# A pure permutation of Steam games does not need move detection for every
# card on the UI thread. Keep the adapter's normal diff for all other updates.
adapter_path = Path(sys.argv[1]) / 'smali_classes4/com/xj/common/view/adapter/MultiViewHolderAdapterKt.smali'
adapter = adapter_path.read_text()
diff_start = '''    new-instance v0, Lcom/xj/common/adapter/VbDiffCallback;

    move-object v1, p0

    check-cast v1, Lcom/xj/common/view/adapter/MultiTypeAdapter;

    invoke-virtual {v1}, Lcom/xj/common/view/adapter/MultiTypeAdapter;->i()Ljava/util/List;

    move-result-object v2

    invoke-direct {v0, v2, p1}, Lcom/xj/common/adapter/VbDiffCallback;-><init>(Ljava/util/List;Ljava/util/List;)V'''
adapter = replace_once(adapter, diff_start, f'''    move-object v1, p0

    check-cast v1, Lcom/xj/common/view/adapter/MultiTypeAdapter;

    invoke-virtual {{v1}}, Lcom/xj/common/view/adapter/MultiTypeAdapter;->i()Ljava/util/List;
    move-result-object v2

    invoke-virtual {{p0}}, Landroidx/recyclerview/widget/RecyclerView$Adapter;->hasStableIds()Z
    move-result v0
    if-nez v0, :super_full_diff

    invoke-static {{v2, p1}}, {controls}->reorderSteamRows(Ljava/util/List;Ljava/util/List;)Z
    move-result v0
    if-eqz v0, :super_full_diff

    const/4 v0, 0x2
    invoke-interface {{p1}}, Ljava/util/List;->size()I
    move-result v2
    sub-int/2addr v2, v0
    invoke-virtual {{p0, v0, v2}}, Landroidx/recyclerview/widget/RecyclerView$Adapter;->notifyItemRangeChanged(II)V
    return-void

    :super_full_diff
    new-instance v0, Lcom/xj/common/adapter/VbDiffCallback;
    invoke-direct {{v0, v2, p1}}, Lcom/xj/common/adapter/VbDiffCallback;-><init>(Ljava/util/List;Ljava/util/List;)V''')
adapter_path.write_text(adapter)
