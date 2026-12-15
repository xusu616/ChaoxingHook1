package com.fredoseep.chaoxinghook.function;

import com.fredoseep.chaoxinghook.function.ModuleLog;
import static com.fredoseep.chaoxinghook.function.HookConfigRepository.getSignConfig;

/** 手势和签到码自动签到的页面识别、填码及脚本注入。 */
final class AutoSignHook {
    private static final String TAG_AUTO_SIGN = "CX.AutoSign";
    private static final java.util.WeakHashMap<android.webkit.WebView, Boolean> attached = new java.util.WeakHashMap<>();

    static void attach(android.webkit.WebView view) {
        if (attached.containsKey(view)) return;
        view.addJavascriptInterface(new SignPageBridge(view), "__cxSignDiagnostics");
        attached.put(view, Boolean.TRUE);
    }

    static void onPageFinished(android.webkit.WebView view) {
        onPageFinished(view, null);
    }

    static void onPageFinished(android.webkit.WebView view, java.lang.reflect.Executable callback) {
        android.net.Uri page = android.net.Uri.parse(view.getUrl() == null ? "" : view.getUrl());
        if (!"mobilelearn.chaoxing.com".equals(page.getHost())) return;
        // 仅采集结构与静态脚本路径，即使自动签到关闭也能诊断入口是否变化。
        view.evaluateJavascript("(function(){var ds=[document],blocked=0;document.querySelectorAll('iframe').forEach(function(f){try{if(f.contentDocument)ds.push(f.contentDocument);else blocked++;}catch(e){blocked++;}});var g=0,c=0,paths=[];ds.forEach(function(d){if(d.getElementById('gesturepwd'))g++;c+=d.querySelectorAll('input[codeIndex]').length;d.querySelectorAll('script[src]').forEach(function(s){try{var u=new URL(s.src,d.location.href);if(u.hostname==='mobilelearn.chaoxing.com'&&u.pathname.endsWith('.js'))paths.push(u.pathname);}catch(e){}});});return JSON.stringify({gesture:g,codeInputs:c,blockedFrames:blocked,scripts:paths});})();", result -> {
            try {
                String json = new org.json.JSONArray("[" + result + "]").getString(0);
                org.json.JSONObject structure = new org.json.JSONObject(json);
                HookDiagnostics.record("签到页面结构", page.getPath(), "FOUND", structure.toString());
                if (callback != null && (structure.optInt("gesture") > 0 || structure.optInt("codeInputs") >= 4)) {
                    SignDexDiscovery.confirmedPageCallback(callback);
                }
            } catch (org.json.JSONException error) {
                HookDiagnostics.record("签到页面结构", page.getPath(), "FAILED", "页面结构读取失败");
            }
        });
        SignConfig cfg = getSignConfig();
        AutoSignPreferences effective = AutoSignSettingsAccess.resolve(view.getContext(), cfg.autoGestureSign, cfg.autoCodeSign);
        if (!effective.getGesture() && !effective.getCode()) {
            view.evaluateJavascript("(function(){var r=window.__cxAutoCodeV1;if(r)r.cancel();})();", null);
            HookDiagnostics.record("自动签到", page.getPath(), "DISABLED", "学习通实际生效的手势和签到码开关均关闭");
            return;
        }
        String cfgLat = cfg.modifyLocation ? cfg.latitude.replaceAll("[^0-9.\\-]", "") : "";
        String cfgLon = cfg.modifyLocation ? cfg.longitude.replaceAll("[^0-9.\\-]", "") : "";
        view.evaluateJavascript(buildAutoCodeSignJs(effective.getGesture(), effective.getCode(), cfgLat, cfgLon),
                result -> {
                    ModuleLog.d(TAG_AUTO_SIGN, "自动签到脚本注入结果: " + result);
                    HookDiagnostics.record("自动签到脚本", page.getPath(),
                        "\"armed\"".equals(result) || "\"pending\"".equals(result) || "\"already\"".equals(result) ? "OBSERVED" : "UNSUPPORTED",
                        "脚本启动结果：" + result);
                });
    }

    static String buildAutoCodeSignJs(boolean gestureOn, boolean codeOn, String cfgLat, String cfgLon) {
        return "(function(){\n"
                + " 'use strict';\n"
                + " var GESTURE_ON=" + gestureOn + ",CODE_ON=" + codeOn + ";\n"
                + " var CFG_LAT='" + cfgLat + "',CFG_LON='" + cfgLon + "';\n"
                + " var previous=window.__cxAutoCodeV1;\n"
                + " if(previous&&previous.gesture===GESTURE_ON&&previous.code===CODE_ON&&previous.current())return 'already';\n"
                + " if(previous)previous.cancel();\n"
                + " function st(o){if(window.__cxSignDiagnostics)window.__cxSignDiagnostics.report(String(o.step),String(o.mode||'page'));}\n"
                + " function structure(kind,o){if(window.__cxSignDiagnostics)window.__cxSignDiagnostics.structure(kind,JSON.stringify(o));}\n"
                + " function scriptsOf(d){return Array.from(d.querySelectorAll('script[src]')).map(function(s){try{return new URL(s.src,d.location.href).pathname;}catch(e){return '';}}).filter(function(p){return /\\.js$/.test(p);});}\n"
                + " function aidOf(search){try{var q=new URLSearchParams(search);return q.get('activeId')||q.get('activePrimaryId')||'';}catch(e){return '';}}\n"
                // 活动只属于当前输入文档，不从其他 iframe 借用活动 ID。
                + " function fieldAid(d){var ai=d.getElementById('activeId');return ai?String(ai.value||''):'';}\n"
                + " function activity(d){return aidOf(d.defaultView.location.search)||fieldAid(d);}\n"
                + " function docs(){var a=[document];var f=document.querySelectorAll('iframe');for(var i=0;i<f.length;i++){try{var d=f[i].contentDocument;if(d)a.push(d);else st({step:'frame-blocked'});}catch(e){st({step:'frame-blocked'});}}return a;}\n"
                + " var tries=0,task=null,stopped=false,cleanups=[];\n"
                + " function cancel(reason){if(stopped)return;stopped=true;cleanups.forEach(function(f){f();});if(window.__cxAutoCodeV1===run)delete window.__cxAutoCodeV1;if(reason&&(!task||!task.done))st({step:reason,mode:task?task.mode:'page'});}\n"
                // iframe 可能在请求期间导航到其他域，此时 DOM 访问会抛出 SecurityError。
                + " function samePage(){\n"
                + "  if(stopped)return false;if(!task)return true;\n"
                + "  try{return task.win.document===task.doc&&(task.win===window||(task.win.frameElement&&task.win.frameElement.isConnected))&&task.win.location.href===task.href&&activity(task.doc)===task.aid&&fieldAid(task.doc)===task.hiddenAid&&task.inputs.every(function(e){return e.isConnected;})&&(task.mode!=='gesture'||task.doc.getElementById('gesturepwd')===task.gesture);}\n"
                + "  catch(e){if(e.name==='SecurityError')return false;throw e;}\n"
                + " }\n"
                + " var run={gesture:GESTURE_ON,code:CODE_ON,current:samePage,cancel:cancel};\n"
                + " window.__cxAutoCodeV1=run;\n"
                + " function fail(step){st({step:step,mode:task?task.mode:'page'});cancel();}\n"
                + " function snapshot(){task.values=task.inputs.map(function(e){return e.value;});}\n"
                + " function valid(){\n"
                + "  if(stopped)return false;\n"
                + "  if(!samePage()||!window.__cxSignDiagnostics.isEnabled(task.mode)||(!task.done&&task.inputs.some(function(e,i){return e.value!==task.values[i];}))){cancel('cancelled');return false;}\n"
                + "  return true;\n"
                + " }\n"
                + " function listen(target,event,handler){target.addEventListener(event,handler,true);cleanups.push(function(){target.removeEventListener(event,handler,true);});}\n"
                + " function userAction(e){if(e.isTrusted)cancel('cancelled');}\n"
                + " listen(window,'pagehide',function(){cancel('cancelled');});\n"
                // 位置解锁：ifopenAddress=1 的页面要等原生定位回调才继续，模拟 jsBridge 推送
                + " function unlock(d2,aid2){\n"
                + "  if(!valid())return;\n"
                + "  try{\n"
                + "   var ioa=d2.getElementById('ifopenAddress');\n"
                + "   if(!ioa||String(ioa.value||'')!=='1'){st({step:'no-loc-needed',mode:task.mode});return;}\n"
                + "   var locWindow=d2.defaultView;\n"
                + "   var x2=new locWindow.XMLHttpRequest();\n"
                + "   x2.onreadystatechange=function(){\n"
                + "    if(x2.readyState!==4)return;\n"
                + "    if(!valid())return;\n"
                + "    var lat='',lon='',txt='';\n"
                + "    try{var j=JSON.parse(x2.responseText);var dd=(j&&j.data)?j.data:j;if(dd){lat=String(dd.locationLatitude||'');lon=String(dd.locationLongitude||'');txt=String(dd.locationText||'');}}catch(e){}\n"
                + "    if(!lat||!lon){\n"
                + "     if(CFG_LAT&&CFG_LON){lat=CFG_LAT;lon=CFG_LON;txt='';st({step:'loc-cfg-coords',mode:task.mode});}\n"
                + "     else{st({step:'loc-no-coords',mode:task.mode});return;}\n"
                + "    }else st({step:'loc-api-coords',mode:task.mode});\n"
                + "    var loc={result:1,address:txt,longitude:parseFloat(lon),latitude:parseFloat(lat)};\n"
                + "    setTimeout(function(){\n"
                + "     if(!valid())return;\n"
                + "     try{if(locWindow.jsBridge&&typeof locWindow.jsBridge.trigger==='function'){locWindow.jsBridge.trigger('CLIENT_USER_LOCATION',loc);st({step:'loc-pushed',mode:task.mode});}else st({step:'no-jsbridge',mode:task.mode});}catch(e){st({step:'loc-push-fail',mode:task.mode});}\n"
                + "    },1200);\n"
                + "   };\n"
                + "   x2.open('GET','/v2/apis/active/getPPTActiveInfo?activeId='+encodeURIComponent(aid2),true);\n"
                + "   x2.send();\n"
                + "  }catch(e){st({step:'loc-push-fail',mode:task.mode});}\n"
                + " }\n"
                + " function boot(){\n"
                + "  if(stopped)return 'cancelled';\n"
                + "  var ds=docs();\n"
                + "  for(var i=0;i<ds.length;i++){\n"
                + "   var d=ds[i];\n"
                + "   var isG=!!d.getElementById('gesturepwd');\n"
                + "   var isC=d.querySelectorAll('input[codeIndex]').length>=4;\n"
                + "   if(!isG&&!isC)continue;\n"
                + "   var mode=isG?'gesture':'code';\n"
                + "   var win=d.defaultView;\n"
                + "   var ev=[],calls=[],selectors=[],paths=[];var jqProbe=win.jQuery;var gestureEl=d.getElementById('gesturepwd');\n"
                + "   if(jqProbe&&jqProbe._data&&gestureEl){var events=jqProbe._data(gestureEl,'events')||{};ev=Object.keys(events);Object.keys(events).forEach(function(name){events[name].forEach(function(e){var source=String(e.handler);calls=calls.concat(source.match(/[A-Za-z_$][\\w.$]*(?=\\s*\\()/g)||[]);selectors=selectors.concat(source.match(/#[A-Za-z_][\\w-]*/g)||[]);paths=paths.concat((source.match(/['\"]\\/[A-Za-z0-9_./-]+/g)||[]).map(function(p){return p.slice(1);}));});});}\n"
                + "   structure('page',{inputs:Array.from(d.querySelectorAll('input')).map(function(e){return e.id||e.name;}),functions:Object.keys(win).filter(function(k){return /sign|gesture|code/i.test(k)&&typeof win[k]==='function';}),events:ev,calls:Array.from(new Set(calls)),selectors:Array.from(new Set(selectors)),paths:Array.from(new Set(paths)),scripts:scriptsOf(d)});\n"
                + "   st({step:'page-found',mode:mode});\n"
                + "   if(mode==='gesture'&&!GESTURE_ON)continue;\n"
                + "   if(mode==='code'&&!CODE_ON)continue;\n"
                + "   var oi=d.getElementById('otherId');\n"
                + "   if(oi&&String(oi.value||'')==='0')continue;\n"
                + "   var aid=activity(d);\n"
                + "   if(!aid){st({step:'no-aid',mode:mode});continue;}\n"
                + "   var inputs=Array.from(d.querySelectorAll('input[codeIndex]'));\n"
                + "   var mi=d.getElementById('mobileInput');if(mi)inputs.push(mi);\n"
                + "   if(isG){inputs=[gestureEl];var hidden=d.getElementById('code');if(hidden)inputs.push(hidden);}\n"
                + "   task={doc:d,win:win,href:win.location.href,aid:aid,hiddenAid:fieldAid(d),mode:mode,gesture:gestureEl,inputs:inputs,done:false};\n"
                + "   snapshot();\n"
                + "   if((mode==='code'&&inputs.some(function(e){return !!e.value;}))||(isG&&gestureEl.value)){cancel('cancelled');return 'manual-input';}\n"
                + "   listen(win,'pagehide',function(){cancel('cancelled');});\n"
                + "   ['input','change','click','submit'].forEach(function(event){listen(d,event,userAction);});\n"
                + "   if(isG){listen(gestureEl,'touchstart',userAction);listen(gestureEl,'pointerdown',userAction);}\n"
                + "   if(!valid())return 'cancelled';\n"
                + "   var x=new win.XMLHttpRequest();\n"
                + "   x.onreadystatechange=function(){\n"
                + "    if(x.readyState!==4)return;\n"
                + "    if(!valid())return;\n"
                + "    if(x.status!==200){fail('http-failed');return;}\n"
                + "    var rd=new DOMParser().parseFromString(x.responseText,'text/html');\n"
                + "    var el=rd.getElementById('code');\n"
                + "    var code=el?String(el.getAttribute('value')||el.value||''):'';\n"
                + "    var keys=[];try{var responseJson=JSON.parse(x.responseText);keys=Object.keys(responseJson);if(responseJson.data&&typeof responseJson.data==='object')keys=keys.concat(Object.keys(responseJson.data).map(function(k){return 'data.'+k;}));}catch(e){}\n"
                + "    structure('response',{inputs:Array.from(rd.querySelectorAll('input')).map(function(e){return e.id||e.name;}),scripts:scriptsOf(rd),jsonKeys:keys,codeLength:code.length});\n"
                + "    var codePattern=mode==='gesture'?/" + SignCodeRules.GESTURE_PATTERN + "/:/" + SignCodeRules.CODE_PATTERN + "/;\n"
                + "    if(!codePattern.test(code)){fail('bad-code');return;}\n"
                + "    st({step:'fetched',mode:mode,len:code.length});\n"
                + "    if(mode==='gesture'){\n"
                + "     var hidden=d.getElementById('code');\n"
                + "     var jq=win.jQuery;\n"
                + "     if(!jq||!jq.fn){try{var f3=document.querySelectorAll('iframe');for(var z=0;z<f3.length;z++){var w=f3[z].contentWindow;if(w.jQuery&&w.jQuery.fn){jq=w.jQuery;break;}}}catch(e){}}\n"
                + "     if(!jq||!jq.fn){fail('no-jquery');return;}\n"
                // 部分 gesture 模板没有 #code 隐藏域，hasPasswd 处理器自行比对/上报
                + "     if(hidden)hidden.value=code;\n"
                + "     task.done=true;\n"
                + "     jq('#gesturepwd',d).trigger('hasPasswd',[code]);\n"
                + "     st({step:'triggered',mode:mode});\n"
                + "     unlock(d,aid);\n"
                + "    }else{\n"
                // 签到码长度 4-8 位可变：格数由活动配置决定（页面按 numberCount 动态补格子），码长必须与格数一致
                + "     var by={},ins=d.querySelectorAll('input[codeIndex]');\n"
                + "     for(var n=0;n<ins.length;n++)by[ins[n].getAttribute('codeIndex')]=ins[n];\n"
                + "     var cnt=ins.length;\n"
                + "     if(cnt<4||cnt>8||code.length!==cnt){fail('unsupported-code-length');return;}\n"
                // 逐格填写。页面的 keydown 处理器会先清空格子，因此绝不能派发 keydown，只走 input/change；
                // 填完再同步隐藏主输入框 #mobileInput（移动端真实输入通道）
                + "     var i2=0;\n"
                + "     function fillNext(){\n"
                + "      if(!valid())return;\n"
                + "      if(i2>=cnt){\n"
                + "       try{\n"
                + "        var mi=d.getElementById('mobileInput');\n"
                + "        if(mi){\n"
                + "         Object.getOwnPropertyDescriptor(win.HTMLInputElement.prototype,'value').set.call(mi,code);\n"
                + "         mi.dispatchEvent(new win.Event('input',{bubbles:true}));\n"
                + "         mi.dispatchEvent(new win.Event('change',{bubbles:true}));\n"
                + "         if(win.jQuery&&win.jQuery.fn)win.jQuery(mi).trigger('input').trigger('propertychange');\n"
                + "        }\n"
                + "       }catch(e){}\n"
                + "       task.done=true;\n"
                + "       st({step:'filled',mode:mode});\n"
                + "       unlock(d,aid);\n"
                + "       return;\n"
                + "      }\n"
                + "      var inp=by[String(i2+1)];\n"
                + "      if(!inp){fail('unsupported-code-length');return;}\n"
                + "      var ch=code.charAt(i2);\n"
                + "      try{inp.focus();}catch(e){}\n"
                + "      Object.getOwnPropertyDescriptor(win.HTMLInputElement.prototype,'value').set.call(inp,ch);\n"
                + "      inp.dispatchEvent(new win.Event('input',{bubbles:true}));\n"
                + "      inp.dispatchEvent(new win.Event('change',{bubbles:true}));\n"
                + "      if(win.jQuery&&win.jQuery.fn)win.jQuery(inp).trigger('input');\n"
                + "      snapshot();\n"
                + "      i2++;\n"
                + "      setTimeout(fillNext,250);\n"
                + "     }\n"
                + "     fillNext();\n"
                + "    }\n"
                + "   };\n"
                + "   x.open('GET','/newsign/gesture?activeId='+encodeURIComponent(aid)+'&type=0',true);\n"
                + "   x.send();\n"
                + "   return 'armed';\n"
                + "  }\n"
                + "  if(++tries<10){setTimeout(boot,600);return 'pending';}\n"
                + "  fail('not-found');return 'not-found';\n"
                + " }\n"
                + " return boot();\n"
                + "})();\n";
    }
}
