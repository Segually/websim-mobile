package dev.segually.websim.ui

/**
 * Server text can contain `♦` (U+2666). Android draws it with the colour-emoji font, which is red; the site shows it as a
 * plain glyph that follows the text colour. U+FE0E asks for the text form and U+FE0F (emoji form) is dropped.
 */
internal fun String.plainGlyphs(): String =
    if ('♦' !in this) this else replace("♦️", "♦").replace("♦", "♦︎")
