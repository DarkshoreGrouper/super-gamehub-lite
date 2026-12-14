.class public final Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;
.super Ljava/lang/Object;
.implements Landroid/view/View$OnClickListener;

.field public static final INSTANCE:Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;

.method static constructor <clinit>()V
    .locals 1

    new-instance v0, Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;
    invoke-direct {v0}, Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;-><init>()V
    sput-object v0, Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;->INSTANCE:Lcom/xj/landscape/launcher/ui/steam/SuperSteamSwitchAccount;
    return-void
.end method

.method private constructor <init>()V
    .locals 0

    invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    return-void
.end method

.method public onClick(Landroid/view/View;)V
    .locals 3

    invoke-virtual {p1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0

    new-instance v1, Landroid/content/Intent;
    const-class v2, Lcom/xj/module/steam/account/change/SteamChangeAccountActivity;
    invoke-direct {v1, v0, v2}, Landroid/content/Intent;-><init>(Landroid/content/Context;Ljava/lang/Class;)V

    invoke-virtual {v0, v1}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    return-void
.end method
