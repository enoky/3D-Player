package com.enoky.threedplayer

import org.junit.Assert.*
import org.junit.Test

class StereoTest {
    @Test
    fun filenames() {
        for ((name, layout) in
            mapOf(
                "Film.HSBS.mkv" to StereoLayout.HSBS,
                "Film full-sbs.MP4" to StereoLayout.FSBS,
                "Film.htab.webm" to StereoLayout.HOU,
                "Film.fou.mov" to StereoLayout.FOU,
                "Movie.Anaglyph.mp4" to StereoLayout.ANAGLYPH,
                "doubtsaboutfilms.mkv" to StereoLayout.MONO,
            )) assertEquals(layout, detect(name).layout)
    }

    @Test
    fun metadataWins() {
        assertEquals(StereoLayout.HOU, detect("Film.HSBS.mkv", StereoLayout.HOU).layout)
        assertEquals(StereoLayout.MONO, detect("Film.FOU.mkv", StereoLayout.MONO).layout)
    }

    @Test
    fun dimensionsOnlySuggest() {
        assertEquals(
            Detection(StereoLayout.MONO, StereoLayout.FSBS),
            detect("film.mkv", null, 3840, 1080),
        )
        assertEquals(StereoLayout.FSBS, detect("film.sbs.mkv", null, 3840, 1080).layout)
        assertEquals(StereoLayout.FOU, detect("film.tab.mkv", null, 1920, 2160).layout)
    }

    @Test
    fun restoresEyeAspectRatio() {
        val eye = 1920 to 1080
        assertEquals(eye, StereoLayout.FSBS.size(3840, 1080))
        assertEquals(eye, StereoLayout.FOU.size(1920, 2160))
        assertEquals(eye, StereoLayout.HSBS.size(1920, 1080))
        assertEquals(eye, StereoLayout.HOU.size(1920, 1080))
    }

    @Test
    fun passThrough() {
        for (layout in
            listOf(StereoLayout.ANAGLYPH, StereoLayout.MONO, StereoLayout.AUTO)) assertFalse(
            StereoSettings(layout = layout).enabled
        )
        assertFalse(StereoSettings(layout = StereoLayout.HSBS, mode = ViewingMode.ORIGINAL).enabled)
        assertTrue(StereoSettings(layout = StereoLayout.FOU).enabled)
    }

    @Test
    fun glassesRestrictions() {
        assertEquals(
            AnaglyphAlgorithm.COLOR,
            StereoSettings(glasses = GlassesType.AMBER).normalized().algorithm,
        )
        assertEquals(AnaglyphAlgorithm.DUBOIS, StereoSettings().normalized().algorithm)
    }
}
