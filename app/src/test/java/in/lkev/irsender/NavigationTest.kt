package `in`.lkev.irsender

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.chip.Chip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** Walks every page the way a person would, on the JVM: no phone needed to catch a crash. */
@RunWith(AndroidJUnit4::class)
class NavigationTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun MainActivity.visible() = listOf(R.id.pageShow, R.id.pageSongs, R.id.pageManual, R.id.pageSettings)
        .single { findViewById<View>(it).isVisible }

    @Test
    fun tabsSettingsAndBack() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val nav = activity.findViewById<BottomNavigationView>(R.id.nav)
                for ((item, page) in listOf(R.id.navSongs to R.id.pageSongs, R.id.navManual to R.id.pageManual, R.id.navShow to R.id.pageShow, R.id.navSongs to R.id.pageSongs)) {
                    nav.selectedItemId = item
                    idle()
                    assertEquals(page, activity.visible())
                    assertEquals(item, nav.selectedItemId)
                }
                activity.findViewById<MaterialToolbar>(R.id.songsToolbar).menu.performIdentifierAction(R.id.actionSettings, 0)
                idle()
                assertEquals(R.id.pageSettings, activity.visible())
                activity.onBackPressedDispatcher.onBackPressed()
                idle()
                assertEquals(R.id.pageSongs, activity.visible())
                activity.onBackPressedDispatcher.onBackPressed()
                idle()
                assertEquals(R.id.pageShow, activity.visible())
            }
        }
    }

    @Test
    fun songTapPlays() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.pickSongButton).performClick()
                idle()
                assertEquals(R.id.pageSongs, activity.visible())
                val list = activity.findViewById<RecyclerView>(R.id.songList)
                list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
                list.layout(0, 0, 1080, 2000)
                assertTrue("songs listed", list.childCount >= 6)
                list.getChildAt(0).performClick()
                idle()
                assertEquals(R.id.pageShow, activity.visible())
            }
        }
    }

    @Test
    fun simpleModeLightsAndRecords() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<BottomNavigationView>(R.id.nav).selectedItemId = R.id.navManual
                idle()
                assertTrue(activity.findViewById<View>(R.id.manualSimple).isVisible)
                activity.findViewById<ViewGroup>(R.id.simplePresets).getChildAt(2).performClick()
                val toolbar = activity.findViewById<MaterialToolbar>(R.id.manualToolbar)
                toolbar.menu.performIdentifierAction(R.id.actionRec, 0)
                idle()
                for (id in listOf(R.id.simpleFlash, R.id.simpleHold, R.id.simpleOff)) {
                    activity.findViewById<View>(id).performClick()
                    idle()
                }
                (activity.findViewById<ViewGroup>(R.id.simpleEffects).getChildAt(1) as Chip).isChecked = true
                idle()
                toolbar.menu.performIdentifierAction(R.id.actionRec, 0)
                idle()
                activity.findViewById<View>(R.id.modeAdvanced).performClick()
                idle()
                assertTrue(activity.findViewById<View>(R.id.manualAdvanced).isVisible)
            }
        }
    }

    @Test
    fun manualControlsRun() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<BottomNavigationView>(R.id.nav).selectedItemId = R.id.navManual
                idle()
                activity.findViewById<View>(R.id.modeAdvanced).performClick()
                idle()
                for (id in listOf(R.id.flashButton, R.id.holdButton, R.id.playEffectButton, R.id.tapButton, R.id.stopEffectButton, R.id.offButton, R.id.stopAllButton)) {
                    activity.findViewById<View>(id).performClick()
                    idle()
                }
                assertEquals(R.id.pageManual, activity.visible())
            }
        }
    }
}
