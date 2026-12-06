package audio.own.podcastplayer.podcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OwnAudioWebTest {
    @Test
    fun `the hosted API's web app is on its own host`() {
        assertEquals("https://app.own.audio", OwnAudioWeb.address("https://api.own.audio"))
        assertEquals("https://app.own.audio", OwnAudioWeb.address("https://API.own.audio/"))
    }

    @Test
    fun `a server someone runs serves it at its own address`() {
        assertEquals("https://music.example.com", OwnAudioWeb.address("https://music.example.com/"))
        assertEquals("http://192.168.1.20:8080", OwnAudioWeb.address("http://192.168.1.20:8080"))
    }

    @Test
    fun `an address without a host has no web app`() {
        assertNull(OwnAudioWeb.address("not an address"))
        assertNull(OwnAudioWeb.address(""))
    }

    @Test
    fun `the follow page and the name`() {
        assertEquals("https://app.own.audio/podcasts/add", OwnAudioWeb.followPage("https://app.own.audio"))
        assertEquals("https://music.example.com/podcasts/add", OwnAudioWeb.followPage("https://music.example.com/"))
        assertEquals("app.own.audio", OwnAudioWeb.name("https://app.own.audio"))
        assertEquals("192.168.1.20", OwnAudioWeb.name("http://192.168.1.20:8080"))
    }
}
