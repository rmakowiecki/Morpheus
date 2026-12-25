package com.rossomak.morpheus

/** What of an image becomes a mask's density. */
public enum class MorpheusGraphMaskSource {
    /** [Alpha] if any pixel is less than fully opaque, otherwise [Brightness]. */
    Auto,

    /** Each pixel's alpha; its colour is ignored. */
    Alpha,

    /** White is dense and black empty, by the sRGB values as stored, times the pixel's alpha. */
    Brightness,
}
