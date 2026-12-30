package app.petalbook.android

import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Google Play takes no app that updates itself. Its manifest and its libraries are looked at as it is built (app/build.gradle.kts, CheckUpdater). */
class NoUpdaterTest {
    @get:Rule val temporary = TemporaryFolder()
    @Test fun nothingOfTheUpdaterIsInIt() {
        assertTrue(AppUpdates.HAS_STORE)
        for (name in listOf("app.petalbook.android.update.Updates", "app.petalbook.android.update.UpdateActivity", "app.petalbook.android.update.UpdateReceiver", "com.google.crypto.tink.subtle.Ed25519Verify"))
            assertThrows(name, ClassNotFoundException::class.java) { Class.forName(name) }
    }

    @Test fun whatTheOtherBuildLeftGoesAndNothingElse() {
        File(temporary.root, "updates").mkdir()
        for (name in listOf("updates/3.apk", "updates/state.json", "kept")) File(temporary.root, name).writeText("x")
        repeat(2) { AppUpdates.tidy(temporary.root) }
        assertEquals(listOf("kept"), temporary.root.list()?.toList())
    }
}
