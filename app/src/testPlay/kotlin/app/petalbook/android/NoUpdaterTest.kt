package app.petalbook.android

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Google Play takes no app that updates itself. Its manifest and its libraries are looked at as it is built (app/build.gradle.kts, CheckUpdater). */
class NoUpdaterTest {
    @Test fun nothingOfTheUpdaterIsInIt() {
        assertTrue(AppUpdates.HAS_STORE)
        for (name in listOf("app.petalbook.android.update.Updates", "app.petalbook.android.update.UpdateActivity", "app.petalbook.android.update.UpdateReceiver", "com.google.crypto.tink.subtle.Ed25519Verify"))
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
    }
}
