package `in`.lkev.irsender

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShowLibraryTest {
    private val library = ShowLibrary(ApplicationProvider.getApplicationContext()).apply { load() }

    private fun show(title: String) =
        """[{"title": "$title", "artist": "Coldplay", "cues": [{"at": "0:01.00", "type": "hold", "color": "#0000FC"}]}]"""

    @Test
    fun importReplacesTheBundledShow() {
        val bundled = library.find("A Sky Full of Stars", "Coldplay")!!
        val imported = library.import(show("A Sky Full of Stars")).single()
        assertTrue(imported.saved && !bundled.saved)
        assertTrue(library.find("A Sky Full of Stars", "Coldplay") === imported)
        assertEquals(1, library.entries.count { it.show.title == "A Sky Full of Stars" })
    }

    @Test
    fun linkMovesAnImportedShowToTheSong() {
        val imported = library.import(show("Sky")).single()
        val linked = library.link(imported, "A Sky Full of Stars (Live in Buenos Aires)", "Coldplay")
        assertEquals("A Sky Full of Stars (Live in Buenos Aires)", linked.show.title)
        assertEquals(imported.show.cues, linked.show.cues)
        assertNull(library.find("Sky", "Coldplay"))
        assertTrue(library.find("A Sky Full of Stars (Live in Buenos Aires)", "Coldplay") === linked)
    }

    @Test
    fun linkCopiesABundledShow() {
        val yellow = library.find("Yellow", "Coldplay")!!
        val linked = library.link(yellow, "Giallo", "Coldplay")
        assertTrue(linked.saved)
        assertNotNull(library.find("Yellow", "Coldplay"))
        assertTrue(library.find("Giallo", "Coldplay") === linked)
    }
}
