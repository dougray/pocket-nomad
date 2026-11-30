package org.nomadpocket.i18n

/**
 * Short words built from numbers at run time ("3 h ago", "SW"), sent through the translation
 * tables so Spanish and French screens don't fall back to English. English shows unchanged.
 */
object LocalizedUnits {
    /** "just now", "12 min ago", "3 h ago", "2 d ago". */
    fun age(seconds: Long): String {
        val s = maxOf(0L, seconds)
        return when {
            s < 90 -> Language.translate("just now")
            s < 3600 -> Language.translate("%@ min ago").replace("%@", "${s / 60}")
            s < 86_400 -> Language.translate("%@ h ago").replace("%@", "${s / 3600}")
            else -> Language.translate("%@ d ago").replace("%@", "${s / 86_400}")
        }
    }

    /** A compass point such as "SW", in the reader's language ("SO" in Spanish and French). */
    fun compass(english: String): String = Language.translate(english)
}
