package app.kinetic.workout.ui.platform

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportFileNameTest {
    @Test
    fun `names become lowercase hyphenated json files`() {
        assertEquals("push-day.json", jsonFileName("Push Day", "kinetic-template"))
        assertEquals("upper-a-heavy.json", jsonFileName("  Upper A / Heavy!! ", "kinetic-template"))
        assertEquals("ppl-6-day.json", jsonFileName("PPL_6-day", "kinetic-plan"))
        assertEquals("día-de-pierna.json", jsonFileName("Día de pierna", "kinetic-plan"))
    }

    @Test
    fun `names without letters or digits use the fallback`() {
        assertEquals("kinetic-template.json", jsonFileName("", "kinetic-template"))
        assertEquals("kinetic-plan.json", jsonFileName("💪 / 🔥", "kinetic-plan"))
    }

    @Test
    fun `long names are capped without a trailing hyphen`() {
        val name = jsonFileName("a".repeat(59) + " b", "kinetic-plan")
        assertEquals("a".repeat(59) + ".json", name)
    }

    @Test
    fun `backup file name carries the date`() {
        assertEquals("kinetic-backup-2026-11-20.json", backupFileName(LocalDate(2026, 11, 20)))
    }
}
