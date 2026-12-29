package `in`.lkev.irsender

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import `in`.lkev.pixmob.Rgb
import `in`.lkev.pixmob.SingleColorExt
import `in`.lkev.pixmob.Time
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** The pages at a phone's size, with the real fonts and icons. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class PagesTest {
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(check: MainActivity.() -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { it.onActivity(check) }
    }

    private fun MainActivity.tab(item: Int) {
        findViewById<BottomNavigationView>(R.id.nav).selectedItemId = item
        idle()
    }

    private fun MainActivity.search(query: String) {
        findViewById<EditText>(R.id.songSearch).setText(query)
        idle()
    }

    private fun MainActivity.songs() = findViewById<RecyclerView>(R.id.songList).children.map { it.findViewById<TextView>(R.id.songItemTitle).text }.toList()

    private fun MainActivity.back() {
        onBackPressedDispatcher.onBackPressed()
        idle()
    }

    private fun MainActivity.bars(keyboard: Int = 0) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 90, 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 72))
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboard))
            .build()
        ViewCompat.dispatchApplyWindowInsets(window.decorView, insets)
        idle()
    }

    private fun width(face: Typeface?) = Paint().apply {
        textSize = 1000f
        typeface = face
    }.measureText("Hamburgefonstiv")

    @Test
    fun playButtonIconIsCentered() = open {
        tab(R.id.navSongs)
        findViewById<RecyclerView>(R.id.songList).getChildAt(0).performClick()
        idle()
        val button = findViewById<MaterialButton>(R.id.playButton)
        assertEquals(getString(R.string.pause), button.contentDescription)
        assertEquals(button.width, button.height)
        val drawn = Bitmap.createBitmap(button.width, button.height, Bitmap.Config.ARGB_8888)
        button.draw(Canvas(drawn))
        val icon = button.iconTint.defaultColor
        val dots = (0 until drawn.height).flatMap { y -> (0 until drawn.width).filter { x -> drawn.getPixel(x, y) == icon }.map { x -> x to y } }
        assertEquals(button.width / 2f, (dots.minOf { it.first } + dots.maxOf { it.first } + 1) / 2f, 1f)
        assertEquals(button.height / 2f, (dots.minOf { it.second } + dots.maxOf { it.second } + 1) / 2f, 1f)
    }

    @Test
    fun textsKeepTheirWeightAndWidth() = open {
        val title = findViewById<TextView>(R.id.songTitle)
        assertEquals(700, title.typeface.weight)
        assertEquals(width(Typeface.create(ResourcesCompat.getFont(this, R.font.archivo_expanded), 700, false)), width(title.typeface), 1f)
        val button = findViewById<TextView>(R.id.pickSongButton)
        assertEquals(600, button.typeface.weight)
        assertEquals(width(Typeface.create(ResourcesCompat.getFont(this, R.font.archivo), 600, false)), width(button.typeface), 1f)
    }

    @Test
    fun toolbarButtonsAreInLineWithTheTitle() = open {
        fun middle(v: View) = IntArray(2).also(v::getLocationInWindow)[1] + v.height / 2f
        fun check(toolbar: Int, button: (MaterialToolbar) -> View, title: (MaterialToolbar) -> View) {
            val bar = findViewById<MaterialToolbar>(toolbar)
            assertEquals(resources.getResourceEntryName(toolbar), middle(title(bar)), middle(button(bar)), 2f)
        }
        val settings: (MaterialToolbar) -> View = { it.findViewById(R.id.actionSettings) }
        val text: (MaterialToolbar) -> View = { bar -> bar.children.first { it is TextView } }
        bars()
        check(R.id.showToolbar, settings, text)
        tab(R.id.navSongs)
        check(R.id.songsToolbar, settings) { it.findViewById(R.id.songSearchField) }
        tab(R.id.navManual)
        check(R.id.manualToolbar, settings, text)
        findViewById<MaterialToolbar>(R.id.manualToolbar).menu.performIdentifierAction(R.id.actionSettings, 0)
        idle()
        check(R.id.settingsToolbar, { bar -> bar.children.first { it is ImageButton } }, text)
    }

    @Test
    fun searchFindsSongs() = open {
        tab(R.id.navSongs)
        assertEquals(6, songs().size)
        assertFalse("the keyboard waits for a tap", findViewById<View>(R.id.songSearch).isFocused)
        search("vida")
        assertEquals(listOf("Viva la Vida"), songs())
        search("paradise")
        assertEquals(emptyList<String>(), songs())
        assertTrue(findViewById<View>(R.id.noSongs).isVisible)
        assertEquals(getString(R.string.no_songs, "paradise"), findViewById<TextView>(R.id.noSongsTitle).text)
        back()
        assertEquals(6, songs().size)
        assertFalse(findViewById<View>(R.id.noSongs).isVisible)
        assertTrue(findViewById<View>(R.id.pageSongs).isVisible)
        back()
        assertTrue(findViewById<View>(R.id.pageShow).isVisible)
    }

    @Test
    fun aSongFoundPlaysAndEndsTheSearch() = open {
        tab(R.id.navSongs)
        search("yellow")
        findViewById<RecyclerView>(R.id.songList).getChildAt(0).performClick()
        idle()
        assertTrue(findViewById<View>(R.id.pageShow).isVisible)
        assertEquals("Yellow", findViewById<TextView>(R.id.songTitle).text)
        tab(R.id.navSongs)
        assertEquals(6, songs().size)
    }

    @Test
    fun eachChannelHasItsWristband() {
        ShowLibrary(ApplicationProvider.getApplicationContext()).import("""{"title": "Sky", "artist": "Coldplay", "groups": [3, 8], "cues": []}""")
        open {
            tab(R.id.navSongs)
            search("sky coldplay")
            findViewById<RecyclerView>(R.id.songList).children.first { it.findViewById<TextView>(R.id.songItemTitle).text == "Sky" }.performClick()
            idle()
            assertEquals(listOf(3, 8), findViewById<LightFieldView>(R.id.field).groups)
            onSent(listOf(Rgb(252, 252, 252) to 3, Rgb.BLACK to 8).map { (color, group) -> SingleColorExt(color, sustain = Time.T3840, release = Time.T0, group = group) })
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            val bar = findViewById<MaterialToolbar>(R.id.showToolbar).children.first { it is TextView } as TextView
            assertTrue("the bar on the first", ColorUtils.calculateContrast(bar.currentTextColor, Color.WHITE) > 7)
            assertTrue("the title on the last", ColorUtils.calculateContrast(findViewById<TextView>(R.id.songTitle).currentTextColor, Color.BLACK) > 7)
        }
    }

    @Test
    fun theKeyboardTakesThePlaceOfTheBar() = open {
        val nav = findViewById<View>(R.id.nav)
        val list = findViewById<View>(R.id.songList)
        val search = findViewById<View>(R.id.songSearch)
        bars()
        tab(R.id.navSongs)
        search.requestFocus()
        bars(keyboard = 900)
        assertFalse(nav.isVisible)
        assertEquals(window.decorView.height - 900, IntArray(2).also(list::getLocationInWindow)[1] + list.height)
        bars()
        assertTrue(nav.isVisible)
        assertFalse(search.isFocused)
    }
}
