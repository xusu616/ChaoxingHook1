package com.fredoseep.chaoxinghook.function;

import com.fredoseep.chaoxinghook.function.ModuleLog;
import java.util.HashSet;
import java.util.Set;
import com.fredoseep.chaoxinghook.xposed.ModernHookCallback;
import com.fredoseep.chaoxinghook.xposed.HookRuntime;

/** WebView Hook 注册和事件分发；具体业务由各功能类实现。 */
public final class WebViewHooks {
    private static final String TAG_WEBVIEW = "CX.WebView";
    private final Set<java.lang.reflect.Method> hookedClientMethods = new HashSet<>();
    private final PostSignHook postSign = new PostSignHook();

    public void install(ClassLoader classLoader) {
        try {
            Class<?> webViewClass = HookRuntime.findClass("android.webkit.WebView", classLoader);
            HookRuntime.hookAllMethods(webViewClass, "setWebViewClient", new ModernHookCallback() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    Object webViewObj = param.thisObject;

                    if (webViewObj instanceof android.webkit.WebView) {
                        android.webkit.WebView view = (android.webkit.WebView) webViewObj;
                        postSign.attach(view);
                        AutoSignHook.attach(view);
                        TeacherQrDiagnostics.attach(view);
                        ImageSaveHook.attach(view);
                    }
                    Object webViewClient = param.args[0];
                    if (webViewClient == null) return;
                    observeClientClass(webViewClient.getClass(), classLoader);
                }
            });

            ModernHookCallback jsInterceptHook = new ModernHookCallback() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (param.args.length > 0 && param.args[0] instanceof String) {
                        String jsCode = (String) param.args[0];

                        jsCode = ExamRiskHook.transformJavascript(jsCode);
                        param.args[0] = DeviceFlagHook.transformJavascript(jsCode);
                    }
                }
            };
            HookRuntime.hookAllMethods(webViewClass, "evaluateJavascript", jsInterceptHook);
            HookRuntime.hookAllMethods(webViewClass, "loadUrl", jsInterceptHook);

        } catch (Throwable t) {
            ModuleLog.e(TAG_WEBVIEW, "Chaoxing AdSkip Error (WebView Hook): ", t);
        }
    }
    public synchronized void observeClientClass(Class<?> clientClass, ClassLoader classLoader) {
        Class<?> targetClass = clientClass;
        while (targetClass != null && !targetClass.getName().equals("java.lang.Object")) {
            hookDeclared(targetClass, "shouldInterceptRequest", new ModernHookCallback() {
                @Override
                protected void beforeHookedMethod(MethodHookParam innerParam) throws Throwable {
                    String url = null;
                    Object requestObj = null;

                    for (Object arg : innerParam.args) {
                        if (arg instanceof String) { url = (String) arg; }
                        else if (arg instanceof android.webkit.WebResourceRequest) {
                            requestObj = arg;
                            Object uriObj = HookRuntime.callMethod(arg, "getUrl");
                            if (uriObj != null) url = uriObj.toString();
                        }
                    }
                    if (url == null) return;

                    ClassLoader loader = classLoader;
                    if (ExamRiskHook.intercept(url, requestObj, innerParam, loader)) return;
                    if (VideoUnlockHook.intercept(url, requestObj, innerParam, loader)) return;
                    if (CopyRestrictionHook.intercept(url, requestObj, innerParam, loader)) return;
                    LocationSignHook.intercept(url, requestObj, innerParam, loader);
                }
            });
            // ===== 页面加载完成注入：手势/位置签到自动完成 =====
            hookDeclared(targetClass, "onPageFinished", new ModernHookCallback() {
                @Override
                protected void afterHookedMethod(MethodHookParam innerParam) throws Throwable {
                    try {
                        if (innerParam.args.length < 2 || !(innerParam.args[0] instanceof android.webkit.WebView)) return;
                        android.webkit.WebView wv = (android.webkit.WebView) innerParam.args[0];
                        AutoSignHook.attach(wv);
                        if (QrDiagnosticsSettings.INSTANCE.getEnabled()) {
                            runPageFeature(QrDiagnosticsPolicy.TEACHER_FEATURE, wv, () -> TeacherQrDiagnostics.inspect(wv));
                        }
                        runPageFeature("自动签到", wv, () -> AutoSignHook.onPageFinished(wv, innerParam.method));
                        runPageFeature("定位签到", wv, () -> postSign.inject(wv));
                        runPageFeature("复制限制解除", wv, () -> CopyRestrictionHook.onPageFinished(wv));
                    } catch (Throwable error) {
                        HookDiagnostics.record("签到网页入口", innerParam.method.toString(), "FAILED", error.getClass().getSimpleName());
                        ModuleLog.e(TAG_WEBVIEW, "页面功能注入失败", error);
                    }
                }
            });
            targetClass = targetClass.getSuperclass();
        }
    }

    private void hookDeclared(Class<?> clazz, String name, ModernHookCallback callback) {
        for (java.lang.reflect.Method method : clazz.getDeclaredMethods()) {
            if (!method.getName().equals(name) || java.lang.reflect.Modifier.isAbstract(method.getModifiers())) continue;
            if (hookedClientMethods.contains(method)) continue;
            HookRuntime.hookMethod(method, callback);
            hookedClientMethods.add(method);
        }
    }

    private void runPageFeature(String feature, android.webkit.WebView view, Runnable action) {
        try {
            action.run();
        } catch (Throwable error) {
            HookDiagnostics.record(feature, view.getClass().getName(), "FAILED", error.getClass().getSimpleName());
            if (QrDiagnosticsPolicy.INSTANCE.allows(QrDiagnosticsSettings.INSTANCE.getEnabled(), feature, view.getClass().getName())) {
                ModuleLog.e(TAG_WEBVIEW, feature + "页面注入失败", error);
            }
        }
    }

}
