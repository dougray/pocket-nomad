package org.nomadpocket.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.nomadpocket.app.guides.ClinicalReview
import org.nomadpocket.i18n.GeneratedTranslations
import java.io.File

class ClinicalReviewTest {
    @Test fun bundledFileSaysNotYetReviewed() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "App/Resources/Guides/clinical-review.json") }.first { it.exists() }
        val review = ClinicalReview.parse(file.readText())
        assertFalse(review.reviewed)
        assertTrue(review.text().startsWith("Not yet reviewed by a licensed clinician."))
    }

    @Test fun signedReviewShowsTheChosenCredit() {
        val review = ClinicalReview.parse("""{"reviewed": true, "credit": "a Texas-licensed paramedic", "date": "2027-01-15"}""")
        assertEquals("The first-aid guides were reviewed by a Texas-licensed paramedic on 2027-01-15.", review.text())
        assertEquals(ClinicalReview.NONE, ClinicalReview.parse("junk"))
        assertTrue(ClinicalReview.parse("""{"reviewed": true, "credit": null}""").text().startsWith("Not yet"))
    }

    @Test fun frenchDayUnit() {
        assertEquals("%@ j %@ h", GeneratedTranslations.fr["%@ d %@ h"])
        assertEquals("Revisión clínica", GeneratedTranslations.es["Clinical review"])
    }
}
