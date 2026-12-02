package com.fredoseep.chaoxinghook.function;

import com.fredoseep.chaoxinghook.function.ModuleLog;

import com.fredoseep.chaoxinghook.xposed.ModernHookCallback;
import com.fredoseep.chaoxinghook.xposed.HookRuntime;

public class MsgReadHook {
    private static final String TAG = "MsgReadHook";

    public static void hook(ClassLoader classLoader){
        try {
            ModuleLog.d(TAG,"injected");
            HookRuntime.findAndHookMethod("com.hyphenate.chat.EMChatManager", classLoader, "ackMessageRead", "java.lang.String", "java.lang.String", ModernHookCallback.DO_NOTHING);
        } catch (Exception e) {
            ModuleLog.e(TAG,"Error 1 "+e.getMessage());
        }
    }
}
