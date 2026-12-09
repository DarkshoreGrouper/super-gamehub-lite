.class public final Lcom/xj/module/steam/game/SteamFamilyLibrary;
.super Ljava/lang/Object;
.source "SteamFamilyLibrary.smali"

# Construct the same account record used by the original owned-games fetch.
.method public static userTable(Lcom/xj/steam/api/bean/SteamAccount;)Lcom/xj/standalone/steam/data/db/tables/SteamUserTable;
    .locals 18

    new-instance v0, Lcom/xj/standalone/steam/data/db/tables/SteamUserTable;

    move-object v1, v0

    move-object/from16 v0, p0

    invoke-virtual {v0}, Lcom/xj/steam/api/bean/SteamAccount;->getId()Ljava/lang/Long;

    move-result-object v2

    invoke-virtual {v0}, Lcom/xj/steam/api/bean/SteamAccount;->getSteamId()J

    move-result-wide v3

    invoke-virtual {v0}, Lcom/xj/steam/api/bean/SteamAccount;->getAccountName()Ljava/lang/String;

    move-result-object v5

    invoke-virtual {v0}, Lcom/xj/steam/api/bean/SteamAccount;->getRefreshToken()Ljava/lang/String;

    move-result-object v6

    const/16 v16, 0xff0

    const/16 v17, 0x0

    const/4 v7, 0x0

    const/16 v8, 0x0

    const/16 v9, 0x0

    const/16 v10, 0x0

    const/16 v11, 0x0

    const/16 v12, 0x0

    const-wide/16 v13, 0x0

    const/16 v15, 0x0

    invoke-direct/range {v1 .. v17}, Lcom/xj/standalone/steam/data/db/tables/SteamUserTable;-><init>(Ljava/lang/Long;JLjava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ZZJLjava/util/Map;ILkotlin/jvm/internal/DefaultConstructorMarker;)V

    return-object v1
.end method

# Confirm the reused authenticated connection belongs to the requested account.
.method public static service(Lcom/xj/standalone/steam/wrapper/XjSteamClient;J)Lin/dragonbra/javasteam/rpc/service/FamilyGroups;
    .locals 4

    const/4 v3, 0x0

    if-eqz p0, :unavailable

    invoke-virtual {p0}, Lcom/xj/standalone/steam/wrapper/XjSteamClient;->F()Ljava/lang/Long;

    move-result-object v0

    if-eqz v0, :unavailable

    invoke-virtual {v0}, Ljava/lang/Long;->longValue()J

    move-result-wide v0

    cmp-long v2, v0, p1

    if-nez v2, :unavailable

    invoke-virtual {p0}, Lcom/xj/standalone/steam/wrapper/XjSteamClient;->G()Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/SteamUnifiedMessages;

    move-result-object v0

    if-eqz v0, :unavailable

    const-class v1, Lin/dragonbra/javasteam/rpc/service/FamilyGroups;

    invoke-virtual {v0, v1}, Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/SteamUnifiedMessages;->createService(Ljava/lang/Class;)Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/UnifiedService;

    move-result-object v3

    check-cast v3, Lin/dragonbra/javasteam/rpc/service/FamilyGroups;

    :unavailable
    return-object v3
.end method

.method public static getGroup(Lin/dragonbra/javasteam/rpc/service/FamilyGroups;J)Lin/dragonbra/javasteam/types/AsyncJobSingle;
    .locals 1

    invoke-static {}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request;->newBuilder()Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request$Builder;

    move-result-object v0

    invoke-virtual {v0, p1, p2}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request$Builder;->setSteamid(J)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request$Builder;

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request$Builder;->build()Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request;

    move-result-object v0

    invoke-virtual {p0, v0}, Lin/dragonbra/javasteam/rpc/service/FamilyGroups;->getFamilyGroupForUser(Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Request;)Lin/dragonbra/javasteam/types/AsyncJobSingle;

    move-result-object v0

    return-object v0
.end method

.method public static getApps(Lin/dragonbra/javasteam/rpc/service/FamilyGroups;Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;)Lin/dragonbra/javasteam/types/AsyncJobSingle;
    .locals 5

    const/4 v4, 0x0

    invoke-static {p1}, Lcom/xj/module/steam/game/SteamFamilyLibrary;->isSuccessful(Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;)Z

    move-result v0

    if-eqz v0, :no_family_group

    invoke-virtual {p1}, Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;->getBody()Lcom/google/protobuf/GeneratedMessage$Builder;

    move-result-object v0

    check-cast v0, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Response$Builder;

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Response$Builder;->getIsNotMemberOfAnyGroup()Z

    move-result v1

    if-nez v1, :no_family_group

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetFamilyGroupForUser_Response$Builder;->getFamilyGroupid()J

    move-result-wide v0

    const-wide/16 v2, 0x0

    cmp-long v2, v0, v2

    if-eqz v2, :no_family_group

    invoke-static {}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request;->newBuilder()Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    move-result-object v2

    invoke-virtual {v2, v0, v1}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->setFamilyGroupid(J)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    const/4 v0, 0x0

    invoke-virtual {v2, v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->setIncludeOwn(Z)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    invoke-virtual {v2, v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->setIncludeExcluded(Z)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    invoke-virtual {v2, v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->setIncludeNonGames(Z)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    sget-object v0, Lcom/xj/standalone/steam/utils/RegionUtils;->a:Lcom/xj/standalone/steam/utils/RegionUtils;

    invoke-virtual {v0}, Lcom/xj/standalone/steam/utils/RegionUtils;->b()Ljava/lang/String;

    move-result-object v0

    invoke-virtual {v2, v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->setLanguage(Ljava/lang/String;)Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;

    invoke-virtual {v2}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request$Builder;->build()Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request;

    move-result-object v0

    invoke-virtual {p0, v0}, Lin/dragonbra/javasteam/rpc/service/FamilyGroups;->getSharedLibraryApps(Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Request;)Lin/dragonbra/javasteam/types/AsyncJobSingle;

    move-result-object v4

    :no_family_group
    return-object v4
.end method

.method private static isSuccessful(Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;)Z
    .locals 2

    if-eqz p0, :failed

    invoke-virtual {p0}, Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;->getResult()Lin/dragonbra/javasteam/enums/EResult;

    move-result-object v0

    sget-object v1, Lin/dragonbra/javasteam/enums/EResult;->OK:Lin/dragonbra/javasteam/enums/EResult;

    if-ne v0, v1, :failed

    const/4 v0, 0x1

    return v0

    :failed
    const/4 v0, 0x0

    return v0
.end method

# Preserve owned-game metadata and order, then append each accessible shared app once.
.method public static merge(Ljava/util/List;Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;)Ljava/util/List;
    .locals 6

    invoke-static {p1}, Lcom/xj/module/steam/game/SteamFamilyLibrary;->isSuccessful(Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;)Z

    move-result v0

    if-eqz v0, :keep_owned

    invoke-virtual {p1}, Lin/dragonbra/javasteam/steam/handlers/steamunifiedmessages/callback/ServiceMethodResponse;->getBody()Lcom/google/protobuf/GeneratedMessage$Builder;

    move-result-object v0

    check-cast v0, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$Builder;

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$Builder;->getAppsList()Ljava/util/List;

    move-result-object v0

    invoke-interface {v0}, Ljava/util/List;->isEmpty()Z

    move-result v1

    if-nez v1, :keep_owned

    new-instance v1, Ljava/util/ArrayList;

    invoke-direct {v1, p0}, Ljava/util/ArrayList;-><init>(Ljava/util/Collection;)V

    new-instance v2, Ljava/util/HashSet;

    invoke-direct {v2}, Ljava/util/HashSet;-><init>()V

    invoke-interface {p0}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object v3

    :read_owned
    invoke-interface {v3}, Ljava/util/Iterator;->hasNext()Z

    move-result v4

    if-eqz v4, :read_shared

    invoke-interface {v3}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v4

    check-cast v4, Lcom/xj/steam/api/bean/SteamGame;

    invoke-virtual {v4}, Lcom/xj/steam/api/bean/SteamGame;->getAppid()I

    move-result v4

    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v4

    invoke-interface {v2, v4}, Ljava/util/Set;->add(Ljava/lang/Object;)Z

    goto :read_owned

    :read_shared
    invoke-interface {v0}, Ljava/util/List;->iterator()Ljava/util/Iterator;

    move-result-object v3

    :next_shared
    invoke-interface {v3}, Ljava/util/Iterator;->hasNext()Z

    move-result v4

    if-eqz v4, :finish

    invoke-interface {v3}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v4

    check-cast v4, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;

    invoke-virtual {v4}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getExcludeReason()Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$ESharedLibraryExcludeReason;

    move-result-object v5

    invoke-virtual {v5}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$ESharedLibraryExcludeReason;->getNumber()I

    move-result v5

    if-nez v5, :next_shared

    invoke-virtual {v4}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getAppid()I

    move-result v5

    if-lez v5, :next_shared

    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v5

    invoke-interface {v2, v5}, Ljava/util/Set;->add(Ljava/lang/Object;)Z

    move-result v5

    if-eqz v5, :next_shared

    invoke-static {v4}, Lcom/xj/module/steam/game/SteamFamilyLibrary;->toSteamGame(Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;)Lcom/xj/steam/api/bean/SteamGame;

    move-result-object v4

    invoke-interface {v1, v4}, Ljava/util/List;->add(Ljava/lang/Object;)Z

    goto :next_shared

    :finish
    return-object v1

    :keep_owned
    return-object p0
.end method

.method private static toSteamGame(Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;)Lcom/xj/steam/api/bean/SteamGame;
    .locals 20

    move-object/from16 v0, p0

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getAppid()I

    move-result v1

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getName()Ljava/lang/String;

    move-result-object v2

    const/4 v3, 0x0

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getRtPlaytime()I

    move-result v4

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getImgIconHash()Ljava/lang/String;

    move-result-object v5

    const/4 v6, 0x0

    const/4 v7, 0x0

    const/4 v8, 0x0

    const/4 v9, 0x0

    const/4 v10, 0x0

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getRtLastPlayed()I

    move-result v11

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getCapsuleFilename()Ljava/lang/String;

    move-result-object v12

    # Shared apps may omit the capsule filename. Use Steam's standard
    # per-app header asset rather than constructing a URL with an empty path.
    invoke-static {v12}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z

    move-result v14

    if-eqz v14, :family_capsule_ready

    const-string v12, "header.jpg"

    :family_capsule_ready
    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getSortAs()Ljava/lang/String;

    move-result-object v13

    const/4 v14, 0x0

    const/4 v15, 0x0

    const/16 v16, 0x0

    const/16 v17, 0x0

    invoke-virtual {v0}, Lin/dragonbra/javasteam/protobufs/steamclient/SteammessagesFamilygroupsSteamclient$CFamilyGroups_GetSharedLibraryApps_Response$SharedApp;->getContentDescriptorsList()Ljava/util/List;

    move-result-object v18

    const/16 v19, 0x0

    new-instance v0, Lcom/xj/steam/api/bean/SteamGame;

    invoke-direct/range {v0 .. v19}, Lcom/xj/steam/api/bean/SteamGame;-><init>(ILjava/lang/String;IILjava/lang/String;ZIIIIILjava/lang/String;Ljava/lang/String;ZZZZLjava/util/List;I)V

    return-object v0
.end method
