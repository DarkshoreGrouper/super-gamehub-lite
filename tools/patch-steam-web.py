#!/usr/bin/env python3
"""Connect Steam Web to the library header and the native Steam startup flow."""

import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
launcher = 'Lcom/xj/landscape/launcher/'
holder = launcher + 'ui/steam/SteamUserInfoViewHolder;'
detail = launcher + 'ui/gamedetail/GameDetailActivity;'
binding = launcher + 'databinding/LlauncherItemSteamUserInfoBinding;'
entity = 'Lcom/xj/common/data/gameinfo/GameDetailEntity;'
params = 'Lcom/xj/common/data/gameinfo/GameStartupParams;'
web = 'Lcom/xj/winemu/sidebar/SuperSteamWebActivity;'
actions = 'Lcom/xj/winemu/sidebar/SuperSteamWebActions;'


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError(f'Expected one Steam Web anchor {old!r}')
    return text.replace(old, new, 1)


def edit(owner, signature, transform):
    path = root / f'smali_classes5/{owner[1:-1]}.smali'
    source = path.read_text()
    matches = list(re.finditer(
        r'(?ms)^\.method [^\n]* ' + re.escape(signature) + r'\n.*?^\.end method',
        source,
    ))
    if len(matches) != 1:
        raise RuntimeError(f'Expected one method {owner}->{signature}')
    match = matches[0]
    path.write_text(source[:match.start()] + transform(match.group()) + source[match.end():])


edit(holder, f'u({launcher}data/model/entity/SteamUserInfoEntity;)V',
     lambda text: once(text, '    return-void\n.end method', f'''
    invoke-virtual {{p0}}, Lcom/xj/common/view/adapter/VBViewHolder;->f()Landroidx/viewbinding/ViewBinding;
    move-result-object p1
    check-cast p1, {binding}
    invoke-virtual {{p1}}, {binding}->getRoot()Lcom/xj/common/view/focus/focus/view/FocusableConstraintLayout;
    move-result-object p1
    invoke-static {{p1}}, {web}->bind(Landroid/view/View;)V

    return-void
.end method'''))

# A2 already runs once game details and startup parameters arrive. The in-process
# ticket prevents an external caller from requesting an automatic Steam action.
edit(detail, 'A2()V', lambda text: once(text, '    .locals 6\n', f'''    .locals 6

    invoke-direct {{p0}}, {detail}->superStartSteamWebAction()Z
    move-result v0
    if-eqz v0, :super_normal_auto_start
    return-void

    :super_normal_auto_start
'''))

path = root / f'smali_classes5/{detail[1:-1]}.smali'
path.write_text(path.read_text() + f'''
.method private superStartSteamWebAction()Z
    .locals 6

    invoke-virtual {{p0}}, Landroid/app/Activity;->getIntent()Landroid/content/Intent;
    move-result-object v0
    if-eqz v0, :no_action
    const-string v1, "superSteamWebRequest"
    invoke-virtual {{v0, v1}}, Landroid/content/Intent;->hasExtra(Ljava/lang/String;)Z
    move-result v1
    if-eqz v1, :no_action

    iget-object v1, p0, {detail}->a:{entity}
    if-eqz v1, :no_action
    invoke-virtual {{v1}}, {entity}->getGame_startup_params()Ljava/util/List;
    move-result-object v2
    if-eqz v2, :no_action
    invoke-interface {{v2}}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v2

    :next_param
    invoke-interface {{v2}}, Ljava/util/Iterator;->hasNext()Z
    move-result v3
    if-eqz v3, :no_action
    invoke-interface {{v2}}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v3
    check-cast v3, {params}
    if-eqz v3, :next_param
    invoke-virtual {{v3}}, {params}->getStart_type()I
    move-result v4
    const/16 v5, 0x57f
    if-ne v4, v5, :next_param

    invoke-virtual {{v1}}, {entity}->getSteamAppId()Ljava/lang/String;
    move-result-object v1
    invoke-static {{v0, v1}}, {actions}->consume(Landroid/content/Intent;Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :no_action

    new-instance v1, {launcher}event/SendClickStartGameEvent;
    invoke-direct {{v1, v3}}, {launcher}event/SendClickStartGameEvent;-><init>({params})V
    const/4 v2, 0x2
    const/4 v3, 0x0
    invoke-static {{v1, v3, v2, v3}}, Lcom/drake/channel/ChannelKt;->c(Ljava/lang/Object;Ljava/lang/String;ILjava/lang/Object;)Lkotlinx/coroutines/Job;
    const/4 v0, 0x1
    return v0

    :no_action
    const/4 v0, 0x0
    return v0
.end method
''')

header = root / 'res/layout/llauncher_item_steam_user_info.xml'
text = header.read_text()
end = '</com.xj.common.view.focus.focus.view.FocusableConstraintLayout>\n'
if not text.endswith(end):
    raise RuntimeError('Steam library header root changed')
header.write_text(text[:-len(end)] + '''    <Button
        android:id="@+id/super_steam_web"
        android:text="Steam Web"
        android:textAllCaps="false"
        android:textColor="@color/comm_white"
        android:textSize="@dimen/sp_12"
        android:layout_width="wrap_content"
        android:layout_height="@dimen/dp_36"
        android:layout_marginTop="@dimen/dp_12"
        android:layout_marginBottom="@dimen/dp_4"
        android:minWidth="0dp"
        android:minHeight="0dp"
        app:layout_constraintTop_toBottomOf="@id/userInfoLandContainer"
        app:layout_constraintBottom_toBottomOf="parent"
        app:layout_constraintEnd_toEndOf="parent" />
''' + end)

manifest = root / 'AndroidManifest.xml'
manifest.write_text(once(manifest.read_text(), '    </application>', '''
        <activity android:name="com.xj.winemu.sidebar.SuperSteamWebActivity"
            android:exported="false"
            android:screenOrientation="sensorLandscape"
            android:configChanges="keyboard|keyboardHidden|orientation|screenLayout|screenSize|smallestScreenSize"
            android:theme="@style/Theme.Component" />
    </application>'''))
