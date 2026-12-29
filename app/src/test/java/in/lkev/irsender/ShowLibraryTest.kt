package `in`.lkev.irsender

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import `in`.lkev.pixmob.HoldCue
import `in`.lkev.pixmob.Rgb

@RunWith(AndroidJUnit4::class)
class ShowLibraryTest {
    private val library = ShowLibrary(ApplicationProvider.getApplicationContext()).apply { load() }

    private fun show(title: String, artist: String = "Coldplay") =
        """[{"title": "$title", "artist": "$artist", "cues": [{"at": "0:01.00", "type": "hold", "color": "#0000FC"}]}]"""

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

    @Test
    fun bundledShowsHaveTheirSpotifySong() {
        assertEquals(6, library.entries.size)
        for (e in library.entries) assertTrue("$e", Spotify.TRACK.matches(library.spotifyLink(e).orEmpty()))
    }

    @Test
    fun anImportWithoutLinkKeepsTheBundledOne() {
        val link = library.spotifyLink(library.find("Yellow", "Coldplay")!!)
        assertEquals(link, library.spotifyLink(library.import(show("Yellow")).single()))
    }

    @Test
    fun linkSetsTheSpotifySong() {
        val yellow = library.find("Yellow", "Coldplay")!!
        val link = "spotify:track:" + "1".repeat(22)
        assertEquals(link, library.spotifyLink(library.link(yellow, "Giallo", "Coldplay", link)))
        assertNull("Yellow's own", library.spotifyLink(library.link(yellow, "Jaune", "Coldplay")))
    }

    @Test
    fun aShowKeepsItsChannels() {
        val lights = """{"at": 1, "type": "hold", "color": "#0000FC", "group": 3}, {"at": 2, "type": "off", "fade": 480, "group": 3}"""
        val imported = library.import("""{"title": "Sky", "artist": "Coldplay", "groups": [3, 8], "cues": [$lights]}""").single()
        val linked = library.link(imported, "A Sky Full of Stars", "Coldplay")
        assertEquals(listOf(3, 8), linked.show.groups)
        assertEquals(imported.show.cues, linked.show.cues)
        val recorded = linked.show.cues + HoldCue(3000, Rgb.BLACK, group = 8)
        val saved = library.save(linked, "A Sky Full of Stars", "Coldplay", 120, recorded)
        assertEquals(listOf(3, 8), saved.show.groups)
        assertEquals(recorded, saved.show.cues)
        assertTrue(library.json(saved), "\"groups\": [3,8]" in library.json(saved))
    }

    @Test
    fun oneArtistOfManyFindsTheShow() {
        val breakaway = library.import(show("Breakaway", "Martin Garrix • Mesto • Wilhelm")).single()
        assertTrue(library.find("Breakaway", "Martin Garrix") === breakaway)
        assertTrue(library.find("Breakaway", "Mesto, Wilhelm") === breakaway)
        assertNull(library.find("Breakaway", "Kelly Clarkson"))
    }

    @Test
    fun searchLooksAtTitleArtistAndAlbum() {
        library.import(show("Don't Panic"))
        library.import(show("Déjà vu", "Beyoncé"))
        fun titles(query: String) = library.search(query).map { it.show.title }
        assertEquals(library.entries, library.search(" "))
        assertEquals(listOf("Viva la Vida"), titles("VIDA viva"))
        assertEquals(listOf("Higher Power", "My Universe"), titles("music of the spheres"))
        assertEquals(listOf("Don't Panic"), titles("dont panic"))
        assertEquals(listOf("Don't Panic"), titles("don’t"))
        assertEquals(listOf("Déjà vu"), titles("deja beyonce"))
        assertEquals(emptyList<String>(), titles("coldplay paradise"))
    }
}
