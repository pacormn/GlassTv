package com.glasstv.launcher;

import static org.junit.Assert.*;
import org.junit.Test;

public class HomeReturnServiceTest {
 @Test public void exactGoogleHomeActivitiesOnly() {
   assertTrue(HomeReturnService.target("com.google.android.tvlauncher", "com.google.android.tvlauncher.MainActivity"));
   assertTrue(HomeReturnService.target("com.google.android.apps.tv.launcherx", "com.google.android.apps.tv.launcherx.home.HomeActivity"));
   assertFalse(HomeReturnService.target("com.google.android.tvlauncher", "com.google.android.tvlauncher.SettingsActivity"));
   assertFalse(HomeReturnService.target("com.google.android.apps.tv.launcherx", "com.google.android.apps.tv.launcherx.OnboardingHomeActivity"));
   assertFalse(HomeReturnService.target("com.android.settings", "com.android.settings.MainActivity"));
   assertFalse(HomeReturnService.target("com.google.android.tvlauncher.fake", "com.google.android.tvlauncher.fake.HomeActivity"));
   assertFalse(HomeReturnService.target("com.google.android.tvlauncher", "android.widget.FrameLayout"));
   assertFalse(HomeReturnService.target(null, null));
 }
}
