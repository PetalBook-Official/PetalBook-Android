package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Test

class PagesBackupTest {
    @Test fun aPageThatComesBackIsAsOldAsItWas() {
        assertEquals(1_798_367_919_000, PagesBackup.milliseconds(1_798_367_919))
        assertEquals(1_798_367_919_123, PagesBackup.milliseconds(1_798_367_919_123))
        assertEquals(0, PagesBackup.milliseconds(0))
    }
}
