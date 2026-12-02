package com.fredoseep.chaoxinghook;

import com.fredoseep.chaoxinghook.xposed.HostContext;
import com.fredoseep.chaoxinghook.function.ModuleLog;


import com.fredoseep.chaoxinghook.function.ClipboardPopKiller;
import com.fredoseep.chaoxinghook.function.ExamImageHook;
import com.fredoseep.chaoxinghook.function.ExamRiskHook;
import com.fredoseep.chaoxinghook.function.MsgReadHook;
import com.fredoseep.chaoxinghook.function.QRTesting;
import com.fredoseep.chaoxinghook.function.SettingsEntryHook;
import com.fredoseep.chaoxinghook.function.WebViewHooks;
import com.fredoseep.chaoxinghook.function.HookDiagnostics;
import com.fredoseep.chaoxinghook.function.SignDexDiscovery;

import com.fredoseep.chaoxinghook.xposed.ModernHookCallback;
import com.fredoseep.chaoxinghook.xposed.HookRuntime;

/** Xposed 入口：仅负责目标包过滤、初始化时机和功能安装。 */
public final class MainHook {
    private static final String TAG_INIT = "CX.Init";
    private static final String TAG_WEBVIEW = "CX.WebView";
    private static final String TAG_EXAM_RISK = "CX.ExamRisk";
    private static final String TAG_EXAM_IMAGE = "CX.ExamImage";
    private static final String TAG_SETTINGS = "CX.Settings";
    private static final String TAG_CLIPBOARD = "CX.Clipboard";
    private static final java.util.concurrent.atomic.AtomicBoolean applicationHooksStarted = new java.util.concurrent.atomic.AtomicBoolean(false);
    private final WebViewHooks webViewHooks = new WebViewHooks();
    private final SettingsEntryHook settingsEntryHook = new SettingsEntryHook();

    public void install(ClassLoader classLoader) {
        ModuleLog.d(TAG_INIT, "=== onPackageReady enter: " + System.currentTimeMillis());
        try{
            MsgReadHook.hook(classLoader);
        } catch (Exception e) {
            ModuleLog.e("MsgReadHook","Error at MsgReadHook "+e.getMessage());
        }

        try {
            ExamRiskHook.installProcessExitHook();
            ModuleLog.i(TAG_EXAM_RISK, "installProcessExitHook OK");
        } catch (Throwable t) {
            ModuleLog.e(TAG_EXAM_RISK, "installProcessExitHook FAILED: ", t);
        }

        try {
            installApplicationReadyHook();
        } catch (Throwable t) {
            ModuleLog.e(TAG_INIT, "Application.attach observer FAILED: ", t);
        }
        try {
            webViewHooks.install(classLoader);
            ModuleLog.i(TAG_WEBVIEW, "installWebViewHooks OK");
        } catch (Throwable t) {
            ModuleLog.e(TAG_WEBVIEW, "installWebViewHooks FAILED: ", t);
        }
        try {
            ExamImageHook.installFileReplaceHook(classLoader);
            ModuleLog.i(TAG_EXAM_IMAGE, "installFileReplaceHook OK");
        } catch (Throwable t) {
            ModuleLog.e(TAG_EXAM_IMAGE, "installFileReplaceHook FAILED: ", t);
        }
        try {
            ExamImageHook.installExamSnapshotHook(classLoader);
            ModuleLog.i(TAG_EXAM_IMAGE, "installExamSnapshotHook OK");
        } catch (Throwable t) {
            ModuleLog.e(TAG_EXAM_IMAGE, "installExamSnapshotHook FAILED: ", t);
        }
        QRTesting.hook(classLoader);
        ModuleLog.d(TAG_INIT, "=== onPackageReady done; business hooks deferred");
    }

    private void installApplicationReadyHook() {
        HookRuntime.findAndHookMethod(android.app.Application.class, "attach",
                android.content.Context.class, new ModernHookCallback() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable()) return;
                        if (param.args.length > 0 && param.args[0] instanceof android.content.Context) {
                            HostContext.attach((android.app.Application) param.thisObject);
                        }
                    }
                });
        // Instrumentation 是 Activity 创建的统一入口，覆盖未调用父类 onCreate 的加固实现。
        HookRuntime.findAndHookMethod(android.app.Instrumentation.class, "callActivityOnCreate", android.app.Activity.class, android.os.Bundle.class,
                new ModernHookCallback() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        android.app.Activity activity = (android.app.Activity) param.args[0];
                        if (!"com.chaoxing.mobile".equals(activity.getPackageName())) return;
                        HostContext.attach(activity.getApplication());
                        initializeApplicationHooks(activity);
                    }
                });
        ModuleLog.i(TAG_INIT, "Application.attach observer registered");
    }

    private void initializeApplicationHooks(android.content.Context context) {
        if (!"com.chaoxing.mobile".equals(context.getPackageName())) return;
        ClassLoader loader = context.getClass().getClassLoader();
        if (loader == null) {
            ModuleLog.e(TAG_INIT, "Activity ready: ClassLoader unavailable");
            return;
        }
        if (!applicationHooksStarted.compareAndSet(false, true)) return;
        ModuleLog.i(TAG_INIT, "Activity ready: context=" + context.getClass().getName()
                + " loader=" + loader);
        HookDiagnostics.initialize(context);
        SignDexDiscovery.initialize(context, loader, webViewHooks);
        try {
            settingsEntryHook.install(loader);
            ModuleLog.i(TAG_SETTINGS, "设置入口观察注册完成（不代表已匹配设置行）");
        } catch (Throwable t) {
            ModuleLog.e(TAG_SETTINGS, "installLongPressModuleEntry FAILED: ", t);
        }
        try {
            ClipboardPopKiller.hook(loader);
        } catch (Throwable t) {
            ModuleLog.e(TAG_CLIPBOARD, "ClipboardPopKiller FAILED: ", t);
        }
    }
}
