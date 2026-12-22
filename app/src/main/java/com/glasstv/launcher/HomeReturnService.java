package com.glasstv.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.app.KeyguardManager;

/** Optional local-only fallback when the vendor remote opens the Google launcher.
 * No window content, key filtering, gestures, or network access.
 */
public final class HomeReturnService extends AccessibilityService {
    static final String OPT_IN="home_return_opt_in";
    static final String PAUSE_UNTIL="home_return_pause_until";
    private long lastRedirect=0L;
    private static volatile HomeReturnService instance;

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("appearance",Context.MODE_PRIVATE);
    }
    static void enable(Context context) {
        settings(context).edit().putBoolean(OPT_IN,true).putLong(PAUSE_UNTIL,0L).apply();
    }
    static void disable(Context context) {
        settings(context).edit().putBoolean(OPT_IN,false).apply();
        HomeReturnService running=instance;
        if(running!=null)running.disableSelf();
    }
    static boolean optedIn(Context context) {
        return settings(context).getBoolean(OPT_IN,false);
    }
    static boolean active() { return instance!=null; }
    static boolean paused(Context context) {
        return settings(context).getLong(PAUSE_UNTIL,0L)>System.currentTimeMillis();
    }
    static void pause(Context context,long millis) {
        settings(context).edit().putLong(PAUSE_UNTIL,System.currentTimeMillis()+millis).apply();
    }
    static boolean target(String pkg,String clazz) {
        // Only known Google TV / Android TV launcher activities, never other apps or system dialogs.
        if(!"com.google.android.tvlauncher".equals(pkg)&&!"com.google.android.apps.tv.launcherx".equals(pkg))return false;
        if(clazz==null||!clazz.startsWith(pkg+".")||!clazz.endsWith("Activity"))return false;
        String name=clazz.toLowerCase(java.util.Locale.ROOT);
        if(name.contains("settings")||name.contains("dialog")||name.contains("setup")
                ||name.contains("onboarding")||name.contains("permission")||name.contains("search"))return false;
        String activity=name.substring(name.lastIndexOf('.')+1);
        return activity.contains("home")||activity.contains("launcher")||activity.equals("mainactivity");
    }
    @Override protected void onServiceConnected() { super.onServiceConnected();instance=this; }
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if(event==null||event.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||!optedIn(this)||paused(this))return;
        if(event.getPackageName()==null||event.getClassName()==null)return;
        if(!target(event.getPackageName().toString(),event.getClassName().toString()))return;
        KeyguardManager keyguard=(KeyguardManager)getSystemService(KEYGUARD_SERVICE);
        if(keyguard!=null&&keyguard.isKeyguardLocked())return;
        long now=SystemClock.elapsedRealtime();
        if(lastRedirect!=0L&&now-lastRedirect<5000L)return;
        lastRedirect=now;
        try {
            startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
        } catch(SecurityException | android.content.ActivityNotFoundException ignored) {
            // OEM background launch rules may veto the redirect; do not loop or override them.
        }
    }
    @Override public void onInterrupt() { }
    @Override public void onDestroy() { if(instance==this)instance=null;super.onDestroy(); }
}
