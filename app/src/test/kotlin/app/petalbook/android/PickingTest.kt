package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickingTest {
    @Test fun theTypesTheInputAsksFor() {
        assertEquals(listOf("image/*"), Picking.types(listOf("image/*")))
        assertEquals(listOf("image/png", "image/jpeg"), Picking.types(listOf("image/png,image/jpeg")))
        assertEquals(listOf("image/png", "image/jpeg"), Picking.types(listOf("image/png", " IMAGE/JPEG ", "image/png")))
        for (all in listOf(emptyList(), listOf(""), listOf(".md,.markdown,.zip"), listOf(".csv", "text/csv"), listOf("nonsense"))) assertEquals(listOf("*/*"), Picking.types(all))
    }

    @Test fun theCameraIsForPictures() {
        assertTrue(Picking.takesPhoto(listOf("image/*")))
        assertTrue(Picking.takesPhoto(listOf("image/png", "image/jpeg")))
        assertFalse(Picking.takesPhoto(listOf("*/*")))
        assertFalse(Picking.takesPhoto(listOf("image/png")))
    }

    @Test fun nothingOfTheAppItself() {
        val own = "app.petalbook.android"
        fun ok(scheme: String?, authority: String?) = Picking.isAllowed(scheme, authority, own)
        assertTrue(ok("content", "com.android.providers.media.documents"))
        assertTrue(ok("content", "10@media"))
        assertTrue(ok("content", "app.petalbook.androidother"))
        for (bad in listOf("app.petalbook.android.files", "0@app.petalbook.android.files", "APP.petalbook.android.files", "app.petalbook.android", "a@b@app.petalbook.android.files", "", null)) assertFalse(bad.toString(), ok("content", bad))
        for (scheme in listOf("file", "http", "CONTENT", "android.resource", null)) assertFalse(ok(scheme, "media"))
    }

    @Test fun whatHasNoTrueSizeIsCopied() {
        assertTrue(Picking.isWhole(5, 5))
        assertFalse(Picking.isWhole(null, 5))
        assertFalse(Picking.isWhole(5, -1))
        assertFalse(Picking.isWhole(4, 5))
        assertFalse(Picking.isWhole(0, 0))
    }
}
