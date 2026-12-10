.class public final Lcom/xj/module/steam/game/SteamInstallAccess;
.super Lkotlin/coroutines/jvm/internal/ContinuationImpl;

# In addition to the standard Steam check, recognize eligible apps returned by
# Steam's authenticated family library. Steam still authorizes depot downloads.
.field private final service:Lcom/xj/module/steam/SteamGameService;
.field private final appId:I
.field private label:I

.method private constructor <init>(Lcom/xj/module/steam/SteamGameService;ILkotlin/coroutines/Continuation;)V
    .locals 0

    invoke-direct {p0, p3}, Lkotlin/coroutines/jvm/internal/ContinuationImpl;-><init>(Lkotlin/coroutines/Continuation;)V
    iput-object p1, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->service:Lcom/xj/module/steam/SteamGameService;
    iput p2, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->appId:I
    return-void
.end method

.method public static check(Lcom/xj/module/steam/SteamGameService;ILkotlin/coroutines/Continuation;)Ljava/lang/Object;
    .locals 2

    new-instance v0, Lcom/xj/module/steam/game/SteamInstallAccess;
    invoke-direct {v0, p0, p1, p2}, Lcom/xj/module/steam/game/SteamInstallAccess;-><init>(Lcom/xj/module/steam/SteamGameService;ILkotlin/coroutines/Continuation;)V
    sget-object v1, Lkotlin/Unit;->a:Lkotlin/Unit;
    invoke-virtual {v0, v1}, Lcom/xj/module/steam/game/SteamInstallAccess;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    return-object v0
.end method

.method public invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;
    .locals 4

    invoke-static {p1}, Lkotlin/ResultKt;->b(Ljava/lang/Object;)V
    invoke-static {}, Lkotlin/coroutines/intrinsics/IntrinsicsKt;->g()Ljava/lang/Object;
    move-result-object v0
    iget v1, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->label:I

    const/4 v2, 0x2
    if-eq v1, v2, :check_library
    const/4 v2, 0x1
    if-eq v1, v2, :check_standard

    iput v2, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->label:I
    sget-object v1, Lcom/xj/standalone/steam/SteamAPI;->a:Lcom/xj/standalone/steam/SteamAPI;
    iget v2, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->appId:I
    invoke-virtual {v1, v2, p0}, Lcom/xj/standalone/steam/SteamAPI;->c0(ILkotlin/coroutines/Continuation;)Ljava/lang/Object;
    move-result-object p1
    if-eq p1, v0, :suspended

    :check_standard
    sget-object v1, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;
    if-eq p1, v1, :allowed

    const/4 v1, 0x2
    iput v1, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->label:I
    iget-object v1, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->service:Lcom/xj/module/steam/SteamGameService;
    invoke-virtual {v1}, Lcom/xj/module/steam/SteamGameService;->K()Lcom/xj/module/steam/game/SteamGameRepository;
    move-result-object v1
    const/4 v2, 0x0
    invoke-virtual {v1, v2, p0}, Lcom/xj/module/steam/game/SteamGameRepository;->displayLibrary(ZLkotlin/coroutines/Continuation;)Ljava/lang/Object;
    move-result-object p1
    if-eq p1, v0, :suspended

    :check_library
    check-cast p1, Ljava/util/List;
    iget v1, p0, Lcom/xj/module/steam/game/SteamInstallAccess;->appId:I
    invoke-interface {p1}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v2

    :next_app
    invoke-interface {v2}, Ljava/util/Iterator;->hasNext()Z
    move-result v3
    if-eqz v3, :denied
    invoke-interface {v2}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v3
    check-cast v3, Lcom/xj/steam/api/bean/SteamGame;
    invoke-virtual {v3}, Lcom/xj/steam/api/bean/SteamGame;->getAppid()I
    move-result v3
    if-ne v1, v3, :next_app

    :allowed
    sget-object v0, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;
    return-object v0

    :denied
    sget-object v0, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;

    :suspended
    return-object v0
.end method
