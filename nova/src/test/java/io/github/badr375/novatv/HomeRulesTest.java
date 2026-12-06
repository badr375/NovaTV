package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HomeRulesTest {
    private static final String OWN = "io.github.badr375.novatv";

    @Test
    public void replacesGoogleTvsHomeButNeverSetupRecoveryOrItself() {
        assertTrue(HomeRules.replaceable("com.google.android.apps.tv.launcherx",
                "com.google.android.apps.tv.launcherx.home.HomeActivity", OWN));
        assertTrue(HomeRules.replaceable("com.google.android.tvlauncher",
                "com.google.android.tvlauncher.MainActivity", OWN));
        // The MiTV-MOSR4's second HOME candidate (upstream #49): its recovery screen must never be covered.
        assertFalse(HomeRules.replaceable("com.google.android.tungsten.setupwraith",
                "com.google.android.tungsten.setupwraith.RecoveryActivity", OWN));
        assertFalse(HomeRules.replaceable("com.google.android.tungsten.setupwraith",
                "com.google.android.tungsten.setupwraith.MainActivity", OWN));
        assertFalse(HomeRules.replaceable("com.android.tv.settings", "com.android.tv.settings.FallbackHome", OWN));
        assertFalse(HomeRules.replaceable("com.android.settings", "com.android.settings.FallbackHome", OWN));
        assertFalse(HomeRules.replaceable("com.google.android.setupwizard", "x.SetupWizardActivity", OWN));
        assertFalse(HomeRules.replaceable(OWN, OWN + ".HomeAlias", OWN));
        assertFalse(HomeRules.replaceable(null, "x", OWN));
        assertFalse(HomeRules.replaceable("a.b", "", OWN));
    }

    @Test
    public void incidentalWindowsAndLiveTv() {
        assertTrue(HomeRules.incidental("com.android.systemui"));
        assertTrue(HomeRules.incidental("com.google.android.inputmethod.latin"));
        assertTrue(HomeRules.incidental(null));
        assertFalse(HomeRules.incidental("com.netflix.ninja"));
        assertTrue(HomeRules.isLiveTv("com.mitv.livetv"));
        assertFalse(HomeRules.isLiveTv("com.netflix.ninja"));
        assertFalse(HomeRules.isLiveTv(null));
    }

    @Test
    public void bootIsTheFirstBindOfANewBootWithinThreeMinutes() {
        assertTrue(HomeRules.firstBindAfterBoot(12, 11, 40_000));
        assertFalse("same boot: Android rebound after an update", HomeRules.firstBindAfterBoot(12, 12, 40_000));
        assertFalse("long after boot: the person just turned the helper on",
                HomeRules.firstBindAfterBoot(12, 11, HomeRules.BOOT_WINDOW_MS + 1));
        assertFalse("boot count unknown", HomeRules.firstBindAfterBoot(-1, 3, 1000));
    }

    @Test
    public void recheckOnlyWhileNothingElseHappened() {
        assertTrue(HomeRules.recheck(false, false, 2));
        assertFalse(HomeRules.recheck(true, false, 2));
        assertFalse("the person opened something else", HomeRules.recheck(false, true, 2));
        assertFalse(HomeRules.recheck(false, false, 0));
    }

    @Test
    public void wakeReclaimsLiveTvOnceAndOnlyJustAfterWake() {
        assertTrue(HomeRules.wakeReclaim("com.mitv.livetv", 1500, false));
        assertFalse(HomeRules.wakeReclaim("com.mitv.livetv", 1500, true));
        assertFalse(HomeRules.wakeReclaim("com.mitv.livetv", HomeRules.WAKE_WINDOW_MS, false));
        assertFalse(HomeRules.wakeReclaim("com.netflix.ninja", 500, false));
        assertFalse(HomeRules.wakeReclaim("com.mitv.livetv", -1, false));
    }

    @Test
    public void optionsRoundTripWithSafeDefaults() {
        HomeRules.Options d = HomeRules.Options.parse(null);
        assertTrue(d.powerOn);
        assertFalse("Instant costs volume repeat on the MOSR4: off unless chosen", d.instant);
        HomeRules.Options o = new HomeRules.Options();
        o.powerOn = false;
        o.instant = true;
        HomeRules.Options back = HomeRules.Options.parse(o.format());
        assertFalse(back.powerOn);
        assertTrue(back.instant);
        HomeRules.Options junk = HomeRules.Options.parse("garbage\n=1\ninstant=maybe\n");
        assertTrue(junk.powerOn);
        assertFalse(junk.instant);
        assertEquals("power_on=1\ninstant=0\n", new HomeRules.Options().format());
    }
}
