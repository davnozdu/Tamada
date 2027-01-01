package ru.tamada.app.audio

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlexSearchTest {
    private fun track(title: String, artist: String) =
        JSONObject().put("title", title).put("grandparentTitle", artist)

    @Test
    fun namedArtistWinsOverSearchOrder() {
        val (artist, title) = CloudMusicDispatcher.splitArtistAndTitle("ABBA — Waterloo")
        assertEquals("ABBA" to "Waterloo", artist to title)
        val found = listOf(track("Waterloo", "Tribute Band"), track("Waterloo", "ABBA"))
        assertEquals("ABBA", CloudMusicDispatcher.pickTrack(found, artist)?.optString("grandparentTitle"))
    }

    @Test
    fun withoutArtistTheBestMatchIsTaken() {
        assertEquals(null to "Катюша", CloudMusicDispatcher.splitArtistAndTitle(" Катюша "))
        assertEquals("А", CloudMusicDispatcher.pickTrack(listOf(track("Катюша", "А"), track("Катюша", "Б")), null)?.optString("grandparentTitle"))
        assertNull(CloudMusicDispatcher.pickTrack(emptyList(), null))
    }
}
