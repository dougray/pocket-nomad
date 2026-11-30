package org.nomadpocket.app

import org.junit.Assert.*
import org.junit.Test
import org.nomadpocket.i18n.AppLanguage
import org.nomadpocket.i18n.GeneratedTranslations
import org.nomadpocket.i18n.Language
import org.nomadpocket.i18n.LocalizedUnits

class LanguageTest {
    @Test fun parsesCodes() {
        assertEquals(AppLanguage.ES, AppLanguage.from("es")); assertEquals(AppLanguage.SYSTEM, AppLanguage.from(null)); assertEquals(AppLanguage.SYSTEM, AppLanguage.from("xx"))
    }

    @Test fun everyEnglishKeyHasBothTranslations() {
        assertEquals(GeneratedTranslations.es.keys, GeneratedTranslations.fr.keys)
        assertTrue(GeneratedTranslations.es.size > 100)
        assertTrue(GeneratedTranslations.es.all { (k, v) -> v.isNotBlank() && k.isNotBlank() })
    }

    @Test fun translatedAndFallback() {
        assertEquals("Ajustes", GeneratedTranslations.es["Settings"])
        assertEquals("Réglages", GeneratedTranslations.fr["Settings"])
        assertEquals("Not translated yet", Language.translate("Not translated yet"))
    }

    @Test fun agesAndCompassPoints() {
        assertEquals("hace %@ h", GeneratedTranslations.es["%@ h ago"])
        assertEquals("il y a %@ j", GeneratedTranslations.fr["%@ d ago"])
        assertEquals("SO", GeneratedTranslations.es["SW"])
        assertEquals("O", GeneratedTranslations.fr["W"])
        assertEquals("3 h ago", LocalizedUnits.age(3 * 3600 + 5))
        assertEquals("12 min ago", LocalizedUnits.age(12 * 60))
        assertEquals("just now", LocalizedUnits.age(-5))
        assertEquals("NW", LocalizedUnits.compass("NW"))
    }
}
