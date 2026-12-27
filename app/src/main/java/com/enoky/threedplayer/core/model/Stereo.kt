package com.enoky.threedplayer

enum class StereoLayout(val label: String) {
    AUTO("Auto"),
    MONO("2D"),
    ANAGLYPH("Existing anaglyph"),
    HSBS("Half SBS"),
    FSBS("Full SBS"),
    HOU("Half top/bottom"),
    FOU("Full top/bottom");

    val horizontal
        get() = this == HSBS || this == FSBS

    val packed
        get() = horizontal || this == HOU || this == FOU

    fun size(width: Int, height: Int) =
        when (this) {
            FSBS -> width / 2 to height
            FOU -> width to height / 2
            else -> width to height
        }
}

enum class ViewingMode(val label: String) {
    GLASSES("Glasses"),
    LEFT("Left eye"),
    RIGHT("Right eye"),
    ORIGINAL("Original"),
}

enum class GlassesType(val label: String) {
    RED("Red / cyan"),
    GREEN("Green / magenta"),
    AMBER("Amber / blue"),
}

enum class AnaglyphAlgorithm(val label: String) {
    DUBOIS("Dubois"),
    COLOR("Color"),
    HALF("Half color"),
    GRAY("Grayscale"),
}

data class StereoSettings(
    val layout: StereoLayout = StereoLayout.AUTO,
    val mode: ViewingMode = ViewingMode.GLASSES,
    val glasses: GlassesType = GlassesType.RED,
    val algorithm: AnaglyphAlgorithm = AnaglyphAlgorithm.DUBOIS,
    val swap: Boolean = false,
    val convergence: Float = 0f,
    val vertical: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
) {
    val enabled
        get() = layout.packed && mode != ViewingMode.ORIGINAL

    fun normalized() =
        if (
            glasses != GlassesType.RED &&
                algorithm !in listOf(AnaglyphAlgorithm.COLOR, AnaglyphAlgorithm.GRAY)
        )
            copy(algorithm = AnaglyphAlgorithm.COLOR)
        else this
}

data class Detection(val layout: StereoLayout, val hint: StereoLayout? = null)

fun detect(
    name: String,
    metadata: StereoLayout? = null,
    width: Int = 0,
    height: Int = 0,
): Detection {
    val tokens = name.uppercase().split(Regex("[^A-Z0-9]+"))
    val ratio = width.toDouble() / height.coerceAtLeast(1)
    val wide = ratio >= 2.7
    val tall = ratio in 0.55..1.15
    fun has(vararg tags: String) = tags.any { it in tokens }
    val layout =
        when {
            metadata == StereoLayout.MONO -> StereoLayout.MONO
            metadata == null && has("ANAGLYPH") -> StereoLayout.ANAGLYPH
            metadata?.horizontal == true ||
                metadata == null && has("SBS", "FSBS", "HSBS", "FULLSBS", "HALFSBS") ->
                if (has("FSBS", "FULLSBS", "FULL") || wide && !has("HSBS", "HALFSBS", "HALF"))
                    StereoLayout.FSBS
                else StereoLayout.HSBS
            metadata == StereoLayout.HOU ||
                has(
                    "OU",
                    "TAB",
                    "HOU",
                    "FOU",
                    "HTAB",
                    "FTAB",
                    "HALFOU",
                    "FULLOU",
                    "HALFTAB",
                    "FULLTAB",
                ) ->
                if (
                    has("FOU", "FTAB", "FULLOU", "FULLTAB", "FULL") ||
                        tall && !has("HOU", "HTAB", "HALF", "HALFOU", "HALFTAB")
                )
                    StereoLayout.FOU
                else StereoLayout.HOU
            else -> StereoLayout.MONO
        }
    val hint =
        if (layout == StereoLayout.MONO && metadata == null)
            when {
                wide -> StereoLayout.FSBS
                tall -> StereoLayout.FOU
                else -> null
            }
        else null
    return Detection(layout, hint)
}
