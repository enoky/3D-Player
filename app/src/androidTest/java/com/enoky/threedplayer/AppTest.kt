package com.enoky.threedplayer

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AppTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigation() {
        ui.onNodeWithText("Open video").assertExists()
        ui.onNodeWithText("Library").performClick()
        ui.onNodeWithText("Search videos").assertExists()
        ui.onNodeWithText("Settings").performClick()
        ui.onNodeWithText("Default glasses").assertExists()
        ui.onNodeWithText("Amber / blue").performClick()
    }

    @Test
    fun playback() {
        val activity = ui.activity
        val model =
            ui.runOnIdle { androidx.lifecycle.ViewModelProvider(activity)[MainModel::class.java] }
        val sample = java.io.File(activity.cacheDir, "test.fsbs.mp4")
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .context
            .assets
            .open(sample.name)
            .use { input -> sample.outputStream().use { input.copyTo(it) } }
        val playback = model.playback
        ui.waitUntil(10_000) { playback.player != null }
        ui.runOnIdle { playback.open(android.net.Uri.fromFile(sample)) }
        ui.waitUntil(20_000) { playback.position > 0 || playback.error != null }
        ui.runOnIdle {
            assertNull(playback.error)
            assertEquals(StereoLayout.FSBS, playback.effective.layout)
            playback.player!!.pause()
            playback.player!!.seekTo(2000)
            playback.adjust(playback.settings.copy(swap = true))
        }
        ui.waitUntil(5000) { playback.position in 1800..2200 }
        ui.onNodeWithText("3D").performClick()
        ui.onNodeWithText("Format").assertIsSelected()
        ui.onNodeWithText("Input").performClick()
        ui.onNodeWithText("Half SBS").performClick()
        ui.runOnIdle { assertEquals(StereoLayout.HSBS, playback.effective.layout) }
        ui.onNodeWithText("Depth").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Vertical alignment (%)").assertIsDisplayed()
        ui.onNodeWithText("Color").assertIsDisplayed().performClick()
        ui.onNodeWithContentDescription("Saturation").assertIsDisplayed()
        ui.onNodeWithText("Glasses").assertIsDisplayed().performClick()
        ui.onNodeWithText("Check lenses").assertIsDisplayed()
        ui.onNodeWithContentDescription("Done").performClick()
        ui.onNodeWithContentDescription("Playback and subtitles").performClick()
        ui.onNodeWithText("Video").assertIsSelected()
        ui.onNodeWithText("Audio / CC").performClick()
        ui.onNodeWithText("Open subtitle file").assertIsDisplayed()
        ui.onNodeWithText("Tools").performClick()
        ui.onNodeWithContentDescription("Screen brightness").assertIsDisplayed()
        ui.runOnIdle { playback.close() }
    }

    @Test
    fun historyAndSettings() {
        val db = Room.inMemoryDatabaseBuilder(ui.activity, LibraryDatabase::class.java).build()
        try {
            runBlocking {
                val dao = db.videos()
                val v = Video("content://test", "sample")
                dao.insert(listOf(v))
                dao.progress(v.uri, 100, 200, 1)
                dao.toggle(v.uri)
                val settings = StereoSettings(StereoLayout.FOU, swap = true)
                dao.remember(v.uri, settings)
                dao.insert(listOf(v))
                assertEquals(100L, dao.get(v.uri)?.position)
                dao.clearHistory()
                val saved = dao.get(v.uri)!!
                assertTrue(saved.favorite)
                assertEquals(0L, saved.position)
                assertEquals(settings, saved.stereo)
            }
        } finally {
            db.close()
        }
    }
}
