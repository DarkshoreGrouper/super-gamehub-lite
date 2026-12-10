#!/usr/bin/env python3
"""Handle unreachable SteamAgent exits and record Steam launch milestones."""
import re
import sys
from pathlib import Path

root = Path(sys.argv[1]) / 'smali_classes4'
bridge = 'Lcom/winemu/openapi/WinUIBridge;'
agent = 'Lcom/winemu/core/controller/SteamAgentController;'
server = 'Lcom/winemu/core/steam_agent/SteamAgentServer;'
status = 'Lcom/winemu/core/steam_agent/StatusData;'
activity = 'Lcom/xj/winemu/WineActivity;'
launcher = 'Lcom/winemu/core/server/environment/plugins/SteamGameLauncherKt;'
steam_info = 'Lcom/winemu/openapi/Config$SteamGameInfo;'
log = 'Lcom/xj/winemu/sidebar/SuperLogHistory;'
string = 'Ljava/lang/String;'
coroutine = 'invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;'


def path(owner):
    return root / f'{owner[1:-1]}.smali'


def once(text, anchor, replacement):
    if text.count(anchor) != 1:
        raise RuntimeError(f'Expected one Steam session anchor {anchor!r}')
    return text.replace(anchor, replacement, 1)


def patch(owner, signature, transform):
    file = path(owner)
    text = file.read_text()
    method = re.search(r'(?m)^\.method [^\n]*' + re.escape(signature)
                       + r'\n[\s\S]*?^\.end method', text)
    if not method:
        raise RuntimeError(f'Missing Steam session method {owner}->{signature}')
    file.write_text(text[:method.start()] + transform(method.group()) + text[method.end():])


with path(agent).open('a') as file:
    file.write(f'''
.method public final superHasClient()Z
    .locals 1

    iget-object v0, p0, {agent}->a:{server}
    if-eqz v0, :disconnected

    iget-object v0, v0, {server}->c:Ljava/util/concurrent/ConcurrentHashMap;
    invoke-virtual {{v0}}, Ljava/util/concurrent/ConcurrentHashMap;->isEmpty()Z
    move-result v0
    if-nez v0, :disconnected

    const/4 v0, 0x1
    return v0

    :disconnected
    const/4 v0, 0x0
    return v0
.end method
''')

exit_dialog = activity[:-1] + '$onCreate$19;'
can_sync = f'''    invoke-static {{v2}}, {activity}->P1({activity})Z

    move-result v2

    if-eqz v2, :cond_1'''
patch(exit_dialog, coroutine, lambda text: once(text, can_sync, '    move-object v3, v2\n\n' + can_sync + f'''

    invoke-static {{v3}}, {activity}->M1({activity}){bridge}
    move-result-object v2
    if-eqz v2, :cond_1
    invoke-virtual {{v2}}, {bridge}->O(){agent}
    move-result-object v2
    invoke-virtual {{v2}}, {agent}->superHasClient()Z
    move-result v2
    if-eqz v2, :cond_1'''))

# The agent may disconnect while the confirmation dialog is open.
confirm = exit_dialog[:-1] + '$dialog$1$1;'
request_sync = f'    invoke-virtual {{p1}}, {agent}->c()V'
patch(confirm, coroutine, lambda text: once(text, request_sync, f'''    invoke-virtual {{p1}}, {agent}->superHasClient()Z
    move-result v0
    if-eqz v0, :super_exit_without_agent

    const-string v0, "Steam exit requested"
    invoke-static {{v0}}, {log}->note({string})V

{request_sync}'''))
patch(confirm, coroutine, lambda text: once(text, '    :cond_1\n    iget-object p1, p0,', f'''    :super_exit_without_agent
    const-string v0, "Steam agent disconnected before exit"
    invoke-static {{v0}}, {log}->note({string})V

    :cond_1
    const/4 v0, 0x0
    iget-object p1, p0,'''))

# A failure in the activity's preliminary callback must not prevent WinEmu
# from closing SteamAgent, Wine and the Android activity.
exit_callback = '    invoke-static {v3, v4}, Lkotlinx/coroutines/BuildersKt;->e(Lkotlin/coroutines/CoroutineContext;Lkotlin/jvm/functions/Function2;)Ljava/lang/Object;'
patch(bridge, 'I()V', lambda text: once(text, exit_callback, f'''    :super_exit_callback_start
{exit_callback}
    :super_exit_callback_end
    .catch Ljava/lang/RuntimeException; {{:super_exit_callback_start .. :super_exit_callback_end}} :super_exit_callback_failed
    goto :cond_0

    :super_exit_callback_failed
    move-exception v3
    const-string v4, "WinEmu exit callback failed"
    invoke-static {{v4}}, {log}->note({string})V
    invoke-static {{v0, v4, v3}}, Landroid/util/Log;->w({string}{string}Ljava/lang/Throwable;)I'''))

event = f'    invoke-virtual {{p1}}, {status}->getEvent(){string}\n\n    move-result-object v0'
patch(agent, f'a({status})V', lambda text: once(text, event, event + f'''

    invoke-virtual {{p1}}, {status}->getAppid()I
    move-result v1
    invoke-static {{v1, v0}}, {log}->steamStatus(I{string})V'''))

patch(launcher, 't(Lcom/winemu/core/server/environment/plugins/ProgramLauncher;Lcom/winemu/core/Wine;'
      f'{string}Lcom/winemu/openapi/Config;)V', lambda text: once(text, '    :super_launcher_ready\n',
      f'''    :super_launcher_ready
    invoke-virtual {{p1}}, {steam_info}->n()I
    move-result v1
    invoke-virtual {{p1}}, {steam_info}->p(){string}
    move-result-object v2
    invoke-static {{v1, v2}}, {log}->steamLaunch(I{string})V

'''))
