.class public final Lcom/xj/landscape/launcher/ui/steam/SuperSteamProfileActivity;
.super Lcom/xj/base/base/activity/BaseVmActivity;
.implements Lcom/xj/common/view/btnmenu/FuncButtonHelper$Provider;

.annotation system Ldalvik/annotation/Signature;
    value = {
        "Lcom/xj/base/base/activity/BaseVmActivity<",
        "Lcom/xj/base/base/viewmodel/BaseViewModel;",
        "Lcom/xj/landscape/launcher/databinding/LlauncherActivityFragmentContainerBinding;",
        ">;"
    }
.end annotation

.method public constructor <init>()V
    .locals 0

    invoke-direct {p0}, Lcom/xj/base/base/activity/BaseVmActivity;-><init>()V
    return-void
.end method

.method public layoutId()I
    .locals 1

    sget v0, Lcom/xj/landscape/launcher/R$layout;->llauncher_activity_fragment_container:I
    return v0
.end method

.method public setVariableId()I
    .locals 1

    const/4 v0, 0x0
    return v0
.end method

.method public initView(Landroid/os/Bundle;)V
    .locals 4

    const/4 v0, 0x0
    const/4 v1, 0x0
    const/4 v2, 0x3
    invoke-static {p0, v0, v1, v2, v1}, Lcom/xj/base/base/activity/BaseVmActivity;->enableImmersionBar$default(Lcom/xj/base/base/activity/BaseVmActivity;ZLcom/gyf/immersionbar/BarHide;ILjava/lang/Object;)V

    invoke-virtual {p0}, Lcom/xj/base/base/fragment/safely/SafelyActivity;->getSupportFragmentManager()Landroidx/fragment/app/FragmentManager;
    move-result-object v0

    sget v1, Lcom/xj/landscape/launcher/R$id;->container:I
    invoke-virtual {v0, v1}, Landroidx/fragment/app/FragmentManager;->m0(I)Landroidx/fragment/app/Fragment;
    move-result-object v2

    # FragmentActivity restores a previously displayed profile before initView.
    if-nez v2, :ready

    new-instance v2, Lcom/xj/winemu/ui/gamelibrary/steam/ui/SteamPersonalInfoFragment;
    invoke-direct {v2}, Lcom/xj/winemu/ui/gamelibrary/steam/ui/SteamPersonalInfoFragment;-><init>()V

    invoke-virtual {v0}, Landroidx/fragment/app/FragmentManager;->q()Landroidx/fragment/app/FragmentTransaction;
    move-result-object v3
    invoke-virtual {v3, v1, v2}, Landroidx/fragment/app/FragmentTransaction;->b(ILandroidx/fragment/app/Fragment;)Landroidx/fragment/app/FragmentTransaction;
    move-result-object v3
    invoke-virtual {v3}, Landroidx/fragment/app/FragmentTransaction;->i()I

    :ready
    return-void
.end method

.method public initObserver()V
    .locals 0

    return-void
.end method

.method public h0(ILandroid/view/View;Lkotlin/jvm/functions/Function1;)V
    .locals 0

    invoke-static {p0, p1, p2, p3}, Lcom/xj/common/view/btnmenu/FuncButtonHelper$Provider$DefaultImpls;->e(Lcom/xj/common/view/btnmenu/FuncButtonHelper$Provider;ILandroid/view/View;Lkotlin/jvm/functions/Function1;)V
    return-void
.end method

.method public onDestroy()V
    .locals 1

    invoke-super {p0}, Lcom/xj/base/base/activity/BaseVmActivity;->onDestroy()V
    sget-object v0, Lcom/xj/common/view/btnmenu/FuncButtonHelper;->c:Lcom/xj/common/view/btnmenu/FuncButtonHelper$Companion;
    invoke-virtual {v0, p0}, Lcom/xj/common/view/btnmenu/FuncButtonHelper$Companion;->d(Lcom/xj/common/view/btnmenu/FuncButtonHelper$Provider;)V
    return-void
.end method

# Keep the Steam profile visible during startup with the normal app window.
.method public pageAnimatorEnter()V
    .locals 2

    invoke-virtual {p0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v0

    const v1, 0x106000c    # android.R.color.black
    invoke-virtual {v0, v1}, Landroid/view/Window;->setBackgroundDrawableResource(I)V

    return-void
.end method

.method public pageAnimatorExit()V
    .locals 0

    invoke-virtual {p0}, Lcom/xj/base/base/activity/BaseVmActivity;->superFinish()V
    return-void
.end method
