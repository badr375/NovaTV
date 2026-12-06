package io.github.badr375.novatv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Whole sequences on the MiTV-MOSR4's HOME candidates (upstream #49): launcherx, setupwraith, NovaTV. */
public class HomeStateTest {
    private static final String OWN = "io.github.badr375.novatv";
    private static final String GTV = "com.google.android.apps.tv.launcherx";
    private static final String GTV_HOME = GTV + ".home.HomeActivity";
    private static final String WRAITH = "com.google.android.tungsten.setupwraith";
    private static final String NOVA = OWN + ".NovaActivity";

    private static HomeState mosr4() {
        HomeState s = new HomeState(OWN);
        s.addHome(GTV, GTV_HOME, null);
        s.addHome(WRAITH, WRAITH + ".RecoveryActivity", null);
        s.addHome(OWN, OWN + ".HomeAlias", NOVA);
        return s;
    }

    @Test
    public void onlyGoogleTvsHomeIsWatched() {
        HomeState s = mosr4();
        assertTrue(s.stockHome.contains(GTV_HOME));
        assertEquals(1, s.stockPackages.size());
        assertEquals(HomeState.NOTHING, s.onWindow(WRAITH, WRAITH + ".RecoveryActivity", false, 1000));
    }

    @Test
    public void homeFromAnAppOpensNovaTvAndStopsLookingOnceItIsInFront() {
        HomeState s = mosr4();
        s.onWindow(OWN, NOVA, false, 0);
        s.onWindow("com.netflix.ninja", "com.netflix.ninja.MainActivity", false, 5000);
        assertEquals(HomeState.REDIRECT, s.onWindow(GTV, GTV_HOME, false, 9000));
        s.onWindow(OWN, NOVA, false, 9200);
        assertFalse("NovaTV is in front", s.onRecheck());
    }

    @Test
    public void googleTvRestartingItselfIsCaughtTwiceAtMost() {
        HomeState s = mosr4();
        assertEquals(HomeState.REDIRECT, s.onWindow(GTV, GTV_HOME, false, 9000));
        // No event for NovaTV: Google TV restarted its home before NovaTV's window became active.
        assertTrue(s.onRecheck());
        assertTrue(s.onRecheck());
        assertFalse(s.onRecheck());
    }

    @Test
    public void recheckStopsWhenThePersonOpensSomethingElse() {
        HomeState s = mosr4();
        s.onWindow(GTV, GTV_HOME, false, 9000);
        s.onWindow("com.google.android.youtube.tv", "x.ShellActivity", false, 9500);
        assertFalse(s.onRecheck());
    }

    @Test
    public void panesAndToastsDoNotCount() {
        HomeState s = mosr4();
        assertEquals(HomeState.NOTHING, s.onWindow(GTV, GTV_HOME, true, 1000));
        assertEquals(HomeState.NOTHING, s.onWindow("com.android.systemui", "x.VolumeDialog", false, 1100));
        assertEquals(HomeState.NOTHING, s.onWindow(null, null, false, 1200));
    }

    @Test
    public void neverALoop() {
        HomeState s = mosr4();
        int opened = 0;
        for (int i = 0; i < 20; i++) if (s.onWindow(GTV, GTV_HOME, false, 1000 + i * 100L) != HomeState.NOTHING) opened++;
        assertEquals(HomeState.LOOP_REDIRECTS, opened);
        assertEquals("allowed again after the window", HomeState.REDIRECT,
                s.onWindow(GTV, GTV_HOME, false, 1000 + HomeState.LOOP_MS + 1));
    }

    @Test
    public void googleTvOpenedOnPurposeStaysUntilAnotherAppOrStandby() {
        HomeState s = mosr4();
        s.onPass();
        assertEquals(HomeState.NOTHING, s.onWindow(GTV, GTV_HOME, false, 1000));
        assertEquals("its own screens keep the pass", HomeState.NOTHING,
                s.onWindow(GTV, GTV + ".settings.SomeActivity", false, 2000));
        assertEquals(HomeState.NOTHING, s.onWindow(GTV, GTV_HOME, false, 3000));
        s.onWindow("com.netflix.ninja", "x", false, 4000);
        assertEquals("an app ends the pass", HomeState.REDIRECT, s.onWindow(GTV, GTV_HOME, false, 9000));

        s.onPass();
        s.onScreenOff();
        s.onScreenOn(20_000);
        assertEquals("standby ends the pass", HomeState.REDIRECT, s.onWindow(GTV, GTV_HOME, false, 21_000));
    }

    @Test
    public void instantHomeKeyAlwaysOpensNovaTv() {
        HomeState s = mosr4();
        s.onPass();
        assertEquals(HomeState.OPEN, s.onHomeKey());
        assertFalse(s.passing);
    }

    @Test
    public void powerOnOpensNovaTvAndReclaimsAResumedInputOnce() {
        HomeState s = mosr4();
        assertTrue(s.onScreenOn(50_000));
        assertEquals(HomeState.OPEN, s.onWindow("com.mitv.livetv", "com.mitv.livetv.tv.MainActivity", false, 51_500));
        assertEquals("only once", HomeState.NOTHING,
                s.onWindow("com.mitv.livetv", "com.mitv.livetv.tv.MainActivity", false, 52_000));
        s.onScreenOff();
        assertEquals("not when the person picks an input later", HomeState.NOTHING,
                s.onWindow("com.mitv.livetv", "com.mitv.livetv.tv.MainActivity", false, 90_000));
    }

    @Test
    public void powerOnOff() {
        HomeState s = mosr4();
        s.powerOn = false;
        assertFalse(s.onScreenOn(50_000));
        assertEquals(HomeState.NOTHING, s.onWindow("com.mitv.livetv", "x", false, 51_000));
        assertEquals("Home still returns to NovaTV", HomeState.REDIRECT, s.onWindow(GTV, GTV_HOME, false, 60_000));
    }
}
