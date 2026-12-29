package com.rossomak.morpheus

/** What of an image becomes a mask's density. */
public enum class MorpheusGraphMaskSource {
    /**
     * [Alpha] if any pixel is transparent, otherwise [Brightness]. In an image, that is any pixel less than fully opaque; in a
     * vector, one less than half opaque, because drawing one leaves faint seams between opaque fills.
     */
    Auto,

    /** Each pixel's alpha; its colour is ignored. */
    Alpha,

    /** White is dense and black empty, by the sRGB values as stored, times the pixel's alpha. */
    Brightness,
}
