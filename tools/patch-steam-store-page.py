#!/usr/bin/env python3
"""Put the Steam Store entry in the native detail header's action row."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
holder = 'Lcom/xj/landscape/launcher/holder/GameDetailHeadViewHolder;'
detail = 'Lcom/xj/common/data/gameinfo/GameDetailEntity;'
activity = 'Lcom/xj/landscape/launcher/ui/gamedetail/GameDetailActivity;'
binding = 'Lcom/xj/landscape/launcher/databinding/LlauncherAdapterTopGameDetailBinding;'
store = 'Lcom/xj/winemu/sidebar/SuperSteamStore;'


def once(text, old, new):
    if text.count(old) != 1:
        raise RuntimeError(f'Missing or ambiguous Store page anchor {old!r}')
    return text.replace(old, new, 1)


def patch(owner, signature, transform):
    path = root / f'smali_classes5/{owner[1:-1]}.smali'
    text = path.read_text()
    match = re.search(r'(?m)^\.method [^\n]*' + re.escape(signature)
                      + r'\n[\s\S]*?^\.end method', text)
    if not match:
        raise RuntimeError(f'Missing Store page method {signature}')
    path.write_text(text[:match.start()] + transform(match.group()) + text[match.end():])


model = '    move-object/from16 v1, p1'
patch(holder, f'B({detail})V', lambda text: once(text, model, model + f'''

    iget-object v2, v0, {holder}->a:{binding}
    iget-object v2, v2, {binding}->layout:Landroid/widget/FrameLayout;
    const/4 v3, 0x0
    if-eqz v1, :super_store_bind
    invoke-virtual {{v1}}, {detail}->getSteamAppId()Ljava/lang/String;
    move-result-object v3

    :super_store_bind
    invoke-static {{v2, v3}}, {store}->bind(Landroid/view/View;Ljava/lang/String;)V
'''))

destroy = '    invoke-super {p0}, Lcom/xj/base/base/activity/BaseVmActivity;->onDestroy()V'
patch(activity, 'onDestroy()V', lambda text: once(text, destroy,
      f'    invoke-static {{p0}}, {store}->close(Landroid/app/Activity;)V\n\n' + destroy))

layout = root / 'res/layout/llauncher_adapter_top_game_detail.xml'
text = layout.read_text()
settings = '        <com.xj.landscape.launcher.view.CustomCallbackFrameLayout android:id="@id/btnSetting"'
text = once(text, settings, '''        <Button
            android:id="@+id/super_steam_store_page"
            android:visibility="gone"
            android:text="Store page"
            android:textAllCaps="false"
            android:textColor="@color/comm_white_f0f0f0"
            android:textSize="@dimen/mw_14sp"
            android:layout_width="wrap_content"
            android:layout_height="@dimen/mw_47dp"
            android:minWidth="0dp"
            android:minHeight="0dp"
            android:paddingHorizontal="@dimen/mw_12dp"
            android:layout_marginStart="@dimen/mw_9dp"
            app:layout_constraintBottom_toBottomOf="@id/download_cl"
            app:layout_constraintTop_toTopOf="@id/download_cl"
            app:layout_constraintStart_toEndOf="@id/download_cl" />
''' + settings)
lines = text.splitlines(keepends=True)
index = next(i for i, line in enumerate(lines) if line.startswith(settings))
lines[index] = once(lines[index], 'app:layout_constraintStart_toEndOf="@id/download_cl"',
                    'app:layout_constraintStart_toEndOf="@id/super_steam_store_page" '
                    'app:layout_goneMarginStart="@dimen/mw_9dp"')
layout.write_text(''.join(lines))
