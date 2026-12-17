package com.xj.winemu.sidebar;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Requests a Steam web access token on the same authenticated Steam connection as GameHub. */
final class SuperSteamWebSession {
    private static final String API = "com.xj.standalone.steam.SteamAPI";
    private static final ClassLoader LOADER = SuperSteamWebSession.class.getClassLoader();

    private SuperSteamWebSession() {}

    static long currentAccount() {
        try {
            return accountId(Class.forName(API).getField("b").get(null));
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return 0;
        }
    }

    static String accessToken(long expectedAccount) throws Exception {
        Class<?> api = Class.forName(API);
        Object account = api.getField("b").get(null);
        if (expectedAccount <= 0 || accountId(account) != expectedAccount) return null;
        Class<?> continuation = Class.forName("kotlin.coroutines.Continuation");
        Object client = await(api.getField("a").get(null),
            api.getMethod("M", account.getClass(), continuation), 20, account);
        if (client == null || currentAccount() != expectedAccount) return null;

        Object id = client.getClass().getMethod("E").invoke(client);
        if (id == null || (Long) id.getClass().getMethod("convertToUInt64").invoke(id) != expectedAccount) {
            return null;
        }
        Object steam = client.getClass().getMethod("C").invoke(client);
        Object authentication = steam.getClass().getMethod("getAuthentication").invoke(steam);
        String refreshToken = (String) account.getClass().getMethod("n").invoke(account);
        if (refreshToken == null || refreshToken.isEmpty()) return null;
        CompletableFuture<?> response = (CompletableFuture<?>) authentication.getClass()
            .getMethod("generateAccessTokenForApp", id.getClass(), String.class, boolean.class)
            .invoke(authentication, id, refreshToken, false);
        Object result = response.get(15, TimeUnit.SECONDS);
        if (result == null || currentAccount() != expectedAccount) return null;
        return (String) result.getClass().getMethod("getAccessToken").invoke(result);
    }

    private static long accountId(Object account) throws ReflectiveOperationException {
        return account == null ? 0 : (Long) account.getClass().getMethod("o").invoke(account);
    }

    static Object await(Object service, Method target, int timeoutSeconds, Object... arguments) throws Exception {
        Class<?> continuation = Class.forName("kotlin.coroutines.Continuation");
        CompletableFuture<Object> result = new CompletableFuture<>();
        Object context = Class.forName("kotlin.coroutines.EmptyCoroutineContext").getField("INSTANCE").get(null);
        Method throwOnFailure = Class.forName("kotlin.ResultKt").getMethod("b", Object.class);
        Object completion = Proxy.newProxyInstance(LOADER, new Class<?>[]{continuation}, (proxy, method, args) -> {
            if ("getContext".equals(method.getName())) return context;
            if ("resumeWith".equals(method.getName())) {
                try {
                    throwOnFailure.invoke(null, args[0]);
                    result.complete(args[0]);
                } catch (ReflectiveOperationException exception) {
                    result.completeExceptionally(exception);
                }
            }
            return null;
        });
        Object[] call = Arrays.copyOf(arguments, arguments.length + 1);
        call[arguments.length] = completion;
        Object immediate = target.invoke(service, call);
        if (!(immediate instanceof Enum<?>) || !"COROUTINE_SUSPENDED".equals(((Enum<?>) immediate).name())) {
            return immediate;
        }
        return result.get(timeoutSeconds, TimeUnit.SECONDS);
    }
}
