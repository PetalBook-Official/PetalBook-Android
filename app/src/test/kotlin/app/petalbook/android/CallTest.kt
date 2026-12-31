package app.petalbook.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTest {
    private val ids = setOf("home", "search", "new", "notifications", "me")
    private fun read(name: String, vararg payload: Pair<String, Any?>) = Call.read(name, mapOf(*payload), ids)
    private fun refused(name: String, vararg payload: Pair<String, Any?>) = (runCatching { read(name, *payload) }.exceptionOrNull() as? Refusal)?.code

    private val bar = arrayOf<Pair<String, Any?>>("active" to "home", "visible" to true, "unread" to 3, "canCreate" to true)

    @Test fun theBarIsRead() {
        assertEquals(Call.Bar(NavBar("home", true, 3, true, null)), read("nav.bar", *bar))
        assertEquals(Call.Bar(NavBar("home", true, 3, true, false)), read("nav.bar", *bar, "room" to false))
        assertEquals(Call.Bar(NavBar("home", true, 3, true, null, true)), read("nav.bar", *bar, "updateReady" to true))
    }

    @Test fun aBarThatIsNotRightIsRefused() {
        for (wrong in listOf("active" to "calendar", "active" to null, "visible" to 1, "visible" to "true", "unread" to -1, "unread" to 1.5, "unread" to "3", "unread" to true, "canCreate" to null, "room" to 0, "room" to "false", "updateReady" to 1)) {
            assertEquals("denied", refused("nav.bar", *bar, wrong))
        }
    }

    @Test fun backAndThemeAreChecked() {
        for ((word, does) in listOf("none" to BackState.Does.NONE, "web" to BackState.Does.WEB, "shell" to BackState.Does.SHELL))
            assertEquals(Call.SetBack(BackState(does, true)), read("nav.back.state", "does" to word, "asks" to true))
        assertEquals("denied", refused("nav.back.state", "does" to "app", "asks" to true))
        assertEquals("denied", refused("nav.back.state", "does" to "web"))
        assertEquals(Call.SetTheme(Theme.DARK), read("theme.set", "mode" to "dark"))
        assertEquals("denied", refused("theme.set", "mode" to "DARK"))
        assertEquals("denied", refused("link.openExternal", "url" to 1))
    }

    @Test fun theColorsOfThePaletteAreTakenWholeOrNotAtAll() {
        fun said(colors: Colors) = Colors.names.zip(colors.toKeep().split(" ")).associate { (name, color) -> name to "#$color" }
        val light = said(Palette.DEFAULT.light)
        val dark = said(Palette.DEFAULT.dark)
        assertEquals(Call.SetColors(Palette.DEFAULT), read("theme.colors", "light" to light, "dark" to dark))
        assertTrue("theme.colors" in Call.names)
        assertEquals("denied", refused("theme.colors"))
        assertEquals("denied", refused("theme.colors", "light" to light))
        assertEquals("denied", refused("theme.colors", "light" to light, "dark" to dark, "mode" to "dark"))
        assertEquals("denied", refused("theme.colors", "light" to light, "dark" to dark - "bar"))
        assertEquals("denied", refused("theme.colors", "light" to light + ("bar" to "#fff"), "dark" to dark))
        assertEquals("denied", refused("theme.colors", "light" to light + ("line" to "#ffffff"), "dark" to dark))
        // Large letters are not the contract's.
        assertEquals("denied", refused("theme.colors", "light" to light + ("bar" to "#F8F1F3"), "dark" to dark))
        // The app's script no longer reads a color off the page.
        assertEquals("unsupported", refused("document.painted", "r" to 10, "g" to 10, "b" to 10))
    }

    @Test fun whatBecameOfABackIsRead() {
        assertEquals(Call.WentBack(3), read("back.went", "press" to 3))
        assertEquals("denied", refused("back.went", "press" to "3"))
        assertEquals(Call.MissedBack(3), read("back.missed", "press" to 3))
        assertEquals("denied", refused("back.missed"))
    }

    private val at = "at" to mapOf("x" to 1, "y" to 2.5, "width" to 32, "height" to 32)
    private fun sheet(vararg payload: Pair<String, Any?>) = read("share.open", at, *payload) as Call.ShareOpen
    private fun notOpened(vararg payload: Pair<String, Any?>) = assertEquals(payload.toList().toString().take(200), "denied", refused("share.open", at, *payload))

    @Test fun whatIsSent() {
        assertEquals(Call.ShareOpen("T", "a note", "https://a.test/x", emptyList()), sheet("title" to "T", "text" to "a note", "url" to "https://a.test/x"))
        assertEquals(Call.ShareOpen(null, null, "https://a.test/x", emptyList()), sheet("text" to " ", "url" to "https://a.test/x"))
        val file = mapOf("path" to "/api/spaces/s/files/a.pdf", "name" to "a.pdf")
        assertEquals(listOf(SharedOut("/api/spaces/s/files/a.pdf", "a.pdf")), sheet("files" to listOf(file)).files)
        notOpened()
        assertEquals("what was pressed has to be said", "denied", refused("share.open", "text" to "x"))
        for (wrong in listOf("url" to "javascript:alert(1)", "url" to "file:///data/x", "url" to "content://x", "url" to "https://a b", "url" to 1, "text" to 1, "text" to "x".repeat(50_001), "title" to "x".repeat(301), "title" to 1))
            notOpened("text" to "words", wrong)
        notOpened("files" to emptyList<Any>())
        notOpened("files" to List(21) { file })
        notOpened("files" to listOf(file), "text" to "both")
        notOpened("files" to listOf(file + ("path" to "/api/session")))
        notOpened("files" to listOf(file - "name"))
        notOpened("files" to "a.pdf")
        assertEquals("the older word is gone", "unsupported", refused("share.send", "text" to "x"))
    }

    @Test fun aPageIsSentAsAPdfByItselfAndUnderAPlainName() {
        fun pdf(name: Any?) = arrayOf<Pair<String, Any?>>("pdf" to mapOf("name" to name))
        assertEquals("会议.pdf", sheet("title" to "T", *pdf("会议.pdf")).pdf)
        for (wrong in listOf(null, 1, "", ".pdf", "a", "a.PDF.exe", "a/b.pdf", "a\\b.pdf", "a\n.pdf", "长".repeat(66) + ".pdf")) notOpened(*pdf(wrong))
        notOpened("text" to "both", *pdf("a.pdf"))
        notOpened("files" to listOf(mapOf("path" to "/api/spaces/s/files/a", "name" to "a")), *pdf("a.pdf"))
        notOpened("pdf" to "a.pdf")
        for (place in Place.entries) {
            assertTrue("share.open.pdf" in Call.listed(place, hasBar = true, hasEngine = false, hasPlaces = false, hasPdf = true))
            assertTrue("where it cannot be made", "share.open.pdf" !in Call.listed(place, hasBar = true, hasEngine = false, hasPlaces = false))
        }
        assertEquals("an ability, not a call", "unsupported", refused("share.open.pdf"))
    }

    @Test fun whatWaitsIsAskedFor() {
        assertEquals(Call.ShareList, read("share.list"))
        assertEquals(Call.ShareDone("0a-1"), read("share.done", "id" to "0a-1"))
        for (wrong in listOf(null, 1, "", "../x", "A", "x".repeat(65))) assertEquals("denied", refused("share.done", "id" to wrong))
        for (place in Place.entries) for (engine in listOf(false, true)) {
            val calls = Call.listed(place, hasBar = true, hasEngine = engine, hasPlaces = engine)
            assertTrue(calls.containsAll(listOf("share.open", "share.list", "share.done")))
            assertTrue("share.send" !in calls && "share.targets" !in calls)
            assertTrue("share.waiting" in Call.listedEvents(place, engine, engine))
        }
    }

    @Test fun filesAreChecked() {
        assertEquals(Call.ShowDownloads, read("downloads.show", "x" to 1, "y" to 2.5, "width" to 32, "height" to 32))
        assertEquals("denied", refused("downloads.show", "x" to 1, "y" to 2, "width" to 32))
        assertEquals("denied", refused("downloads.show", "x" to "1", "y" to 2, "width" to 32, "height" to 32))
        assertEquals(Call.Fetch("/api/x", null), read("file.fetch", "url" to "/api/x"))
        assertEquals("denied", refused("file.fetch"))
        assertEquals(Call.FileBegins("a", "", 0), read("file.begin", "name" to "a", "type" to "", "size" to 0))
        assertEquals("denied", refused("file.begin", "name" to "a", "type" to "", "size" to -1))
        assertEquals("hi", (read("file.part", "file" to 1, "data" to "aGk=") as Call.FilePart).bytes.decodeToString())
        assertEquals("denied", refused("file.part", "file" to 1, "data" to "a*"))
        assertEquals("denied", refused("file.part", "data" to "aGk="))
        assertEquals("denied", refused("file.end", "file" to 1))
    }

    @Test fun whatIsNotMadeIsUnsupported() {
        for (name in listOf("", "share.receive", "statusbar.share", "nav.changed", "app.show", "page.print")) assertEquals("unsupported", refused(name))
        // Everything the page is told of is known here.
        // But the word that the sign-out takes `keep`, which is no call.
        for (name in Call.names - "account.signOut.keep") assertTrue(name, refused(name) != "unsupported")
    }

    @Test fun theSignInIsChecked() {
        assertEquals(Call.SignsIn(false), read("account.signIn"))
        assertEquals(Call.SignsIn(true), read("account.signIn", "again" to true))
        assertEquals("denied", refused("account.signIn", "again" to "true"))
        assertEquals(Call.SignOut(null), read("account.signOut"))
        assertEquals(Call.SignOut(true), read("account.signOut", "keep" to true))
        assertEquals("denied", refused("account.signOut", "keep" to 1))
        assertEquals(Call.GoOutside(AppSignIn.Way("acme", "a@b.test", "i", "l")), read("signin.external", "provider" to "acme", "address" to "a@b.test", "invite" to "i", "link" to "l"))
        assertEquals(Call.GoOutside(AppSignIn.Way("acme", tenant = "t", isAgain = true)), read("account.reauthenticate", "provider" to "acme", "tenant" to "t"))
        // What does not belong to the one is not passed on by the other.
        assertEquals(Call.GoOutside(AppSignIn.Way("acme")), read("signin.external", "provider" to "acme", "tenant" to "t"))
        for (name in listOf("signin.external", "account.reauthenticate")) for (wrong in listOf(null, "", 1, "x".repeat(2049))) assertEquals("denied", refused(name, "provider" to wrong))
        assertEquals("denied", refused("signin.external", "provider" to "acme", "link" to 1))
        assertEquals(Call.Unsent(2), read("unsent.changed", "count" to 2))
        for (wrong in listOf(null, -1, "1", true)) assertEquals("denied", refused("unsent.changed", "count" to wrong))
        assertEquals("denied", refused("request.body"))
    }

    @Test fun whereThePageIs() {
        assertEquals(Call.Page(PageEntry("k", 12, "s", false, 3)), read("nav.page", "key" to "k", "scroll" to 12, "scope" to "s", "index" to 3))
        assertEquals(Call.Page(PageEntry("k", 0, "s", true, null)), read("nav.page", "key" to "k", "scroll" to 0, "scope" to "s", "private" to true))
        fun slide(vararg more: Pair<String, Any?>) = arrayOf("key" to "k", "scroll" to 0, "scope" to "s", *more)
        val began = 1_800_000_000_000
        assertEquals(Slide(true, began), (read("nav.page", *slide("how" to "open", "began" to began)) as Call.Page).slide)
        assertEquals(Slide(false, began), (read("nav.page", *slide("how" to "back", "began" to began)) as Call.Page).slide)
        assertEquals(Slide(true, began, Pace(400, Curve(0.3, 0.35, 0.1, 1.0))), (read("nav.page", *slide("how" to "open", "began" to began, "ms" to 400, "curve" to listOf(0.3, 0.35, 0.1, 1))) as Call.Page).slide)
        // The page is another one, however wrong these are.
        assertEquals(Slide(true, began), (read("nav.page", *slide("how" to "open", "began" to began, "ms" to "slow", "curve" to 4)) as Call.Page).slide)
        assertEquals(null, (read("nav.page", *slide("how" to "none")) as Call.Page).slide)
        for (wrong in listOf(slide("how" to "open"), slide("how" to "up", "began" to began), slide("how" to "back", "began" to "now"), slide("how" to "back", "began" to -1L)))
            assertEquals("denied", refused("nav.page", *wrong))
        assertEquals("denied", refused("nav.page", "key" to "k", "scroll" to -1, "scope" to "s"))
        assertEquals("denied", refused("nav.page", "key" to "", "scroll" to 0, "scope" to "s"))
        assertEquals("denied", refused("nav.page", "key" to "k", "scroll" to 0, "scope" to "s".repeat(201)))
        assertEquals("denied", refused("nav.page", "key" to "k", "scroll" to 0, "scope" to "s", "private" to "yes"))
        assertEquals(Call.Page(PageEntry("k", 0, "s", index = 2, isRoot = true)), read("nav.page", "key" to "k", "index" to 2, "scroll" to 0, "scope" to "s", "first" to true))
        assertEquals(Call.Page(PageEntry("k", 0, "s", index = 2)), read("nav.page", "key" to "k", "index" to 2, "scroll" to 0, "scope" to "s", "first" to false))
        assertEquals("denied", refused("nav.page", "key" to "k", "scroll" to 0, "scope" to "s", "first" to 1))
    }

    @Test fun whatBecameOfBack() {
        assertEquals(Call.Layers(true), read("nav.layers", "open" to true))
        assertEquals("denied", refused("nav.layers"))
        assertEquals(Call.BackDone(3, true), read("nav.back.done", "result" to "arrived", "n" to 3))
        for (result in listOf("stayed", "asking")) assertEquals(Call.BackDone(null, false), read("nav.back.done", "result" to result))
        assertEquals("denied", refused("nav.back.done", "result" to "left"))
        for (n in listOf("3", 0, -1, 1.5, true)) assertEquals("denied", refused("nav.back.done", "result" to "arrived", "n" to n))
        assertEquals("denied", refused("nav.back.done", "n" to 3))
    }

    @Test fun whatIsSaidOfASignOutIsChecked() {
        assertEquals(Call.StorageCleared, read("storage.cleared"))
        assertEquals(Call.SessionSaid(isOver = true, why = false), read("session.said", "over" to true, "why" to false))
        for (wrong in listOf(null, "true", 1)) assertEquals("denied", refused("session.said", "over" to wrong, "why" to false))
    }

    @Test fun whatIsKeptOnTheDevice() {
        assertEquals(Call.ListCopies, Call.read("copies.list", emptyMap(), emptySet()))
        assertEquals(Call.SetCopy("s1", keep = true, sure = false), Call.read("copies.set", mapOf("space" to "s1", "keep" to true), emptySet()))
        assertEquals(Call.SetCopy("s1", keep = false, sure = true), Call.read("copies.set", mapOf("space" to "s1", "keep" to false, "sure" to true), emptySet()))
        for (wrong in listOf(mapOf("space" to "s1"), mapOf("keep" to true), mapOf("space" to "", "keep" to true), mapOf("space" to "s1", "keep" to 1), mapOf("space" to "s1", "keep" to true, "sure" to "yes")))
            assertEquals("$wrong", "denied", (runCatching { Call.read("copies.set", wrong, emptySet()) }.exceptionOrNull() as? Refusal)?.code)
        // Only where there is an engine, so not among those of every build.
        for (name in Call.ofEngine + Call.eventsOfEngine) assertTrue(name !in Call.names && name !in Call.events)
    }

    @Test fun whatASignOutDoesWithChanges() {
        assertEquals(Call.SignOut(null), Call.read("account.signOut", emptyMap(), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.SEND), Call.read("account.signOut", mapOf("keep" to false, "changes" to "send"), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.DISCARD), Call.read("account.signOut", mapOf("keep" to false, "changes" to "discard"), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.EXPORT), Call.read("account.signOut", mapOf("keep" to false, "changes" to "export"), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.LEAVE), Call.read("account.signOut", mapOf("keep" to false, "changes" to "leave"), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.EVERYTHING), Call.read("account.signOut", mapOf("keep" to false, "changes" to "discard", "everything" to true), emptySet()))
        assertEquals(Call.SignOut(false, Engine.Changes.DISCARD), Call.read("account.signOut", mapOf("keep" to false, "changes" to "discard", "everything" to false), emptySet()))
        // Beside `discard` alone, and it has no word of its own.
        for (wrong in listOf(mapOf("everything" to true), mapOf("changes" to "send", "everything" to true), mapOf("changes" to "export", "everything" to true), mapOf("changes" to "leave", "everything" to true), mapOf("changes" to "discard", "everything" to 1), mapOf("changes" to "everything")))
            assertEquals("$wrong", "denied", (runCatching { Call.read("account.signOut", wrong, emptySet()) }.exceptionOrNull() as? Refusal)?.code)
        // Never taken for one that may lose them.
        for (wrong in listOf("Discard", "", 1)) assertEquals("denied", (runCatching { Call.read("account.signOut", mapOf("changes" to wrong), emptySet()) }.exceptionOrNull() as? Refusal)?.code)
    }

    /** The page gives no address, and one that it gives is not looked at. */
    @Test fun theStoreIsOpenedFromEveryPlace() {
        assertEquals(Call.OpenStore, Call.read("update.store", emptyMap(), emptySet()))
        assertEquals(Call.OpenStore, Call.read("update.store", mapOf("url" to "https://b.test/app.apk", "min" to "9.9.9"), emptySet()))
        for (place in Place.entries) for (hasEngine in listOf(true, false)) assertTrue("update.store" in Call.listed(place, hasBar = false, hasEngine, hasPlaces = hasEngine))
    }

    @Test fun onlyAnAppThatUpdatesItselfHasTheCallsForIt() {
        val own = listOf("update.state", "update.check", "update.download", "update.restart")
        for (place in Place.entries) {
            fun calls(hasStore: Boolean, hasUpdate: Boolean) = Call.listed(place, hasBar = true, hasEngine = false, hasPlaces = false, hasStore = hasStore, hasUpdate = hasUpdate).filter { it.startsWith("update.") }
            assertEquals("from a store", listOf("update.store"), calls(hasStore = true, hasUpdate = false))
            assertEquals("from the website", (own + "update.store").toSet(), calls(hasStore = false, hasUpdate = true).toSet())
            assertEquals("without an address for updates", emptyList<String>(), calls(hasStore = false, hasUpdate = false))
            assertTrue("update.changed" in Call.listedEvents(place, hasEngine = false, hasPlaces = false, hasUpdate = true))
            assertTrue("update.changed" !in Call.listedEvents(place, hasEngine = false, hasPlaces = false))
        }
        // What is not listed is unknown, and not wrong.
        assertTrue(own.all(Call::isOfContract))
        assertEquals(listOf(Call.UpdateState, Call.UpdateCheck, Call.UpdateDownload, Call.UpdateRestart), own.map { Call.read(it, mapOf("url" to "https://b.test"), emptySet()) })
    }

    @Test fun whatThePageWrites() {
        fun read(vararg more: Pair<String, Any?>) = Call.read("engine.request", mapOf("method" to "PUT", "path" to "/device/api/spaces/s", "headers" to mapOf("Content-Type" to "application/json"), "size" to 3) + more, emptySet())
        assertEquals(Call.Writes("PUT", "/device/api/spaces/s", mapOf("Content-Type" to "application/json"), 3), read())
        for (wrong in listOf("method" to "GET", "method" to "put", "path" to "/api/spaces/s", "path" to "https://a.test/device/api/x", "path" to null, "headers" to mapOf("A" to 1), "size" to -1, "size" to Call.MOST_WRITTEN + 1, "size" to null))
            assertEquals("$wrong", "denied", (runCatching { read(wrong) }.exceptionOrNull() as? Refusal)?.code)
        assertEquals(Call.ExportCopy("s1"), Call.read("copies.export", mapOf("space" to "s1"), emptySet()))
        assertEquals("denied", (runCatching { Call.read("copies.export", emptyMap(), emptySet()) }.exceptionOrNull() as? Refusal)?.code)
    }

    @Test fun aBodyIsPutTogetherAsItWas() {
        val written = Bridge.Written(Call.Writes("PUT", "/device/api/x", emptyMap(), 5))
        assertTrue(written.takes(byteArrayOf(0, -1, 2)) && !written.isWhole)
        assertTrue("more than was said", !written.takes(ByteArray(3)) && !written.takes(ByteArray(0)))
        assertTrue(written.takes(byteArrayOf(3, 4)) && written.isWhole)
        assertEquals(listOf<Byte>(0, -1, 2, 3, 4), written.body.toList())
        assertTrue(Bridge.Written(Call.Writes("DELETE", "/device/api/x", emptyMap(), 0)).isWhole)
    }

    @Test fun aLongAnswerIsNeverCutInASign() {
        assertEquals(listOf("ab", "c", "🌼", "d"), Bridge.split("abc🌼d", 2))
        assertEquals(emptyList<String>(), Bridge.split("", 2))
        assertEquals("🌼🌼x".repeat(9), Bridge.split("🌼🌼x".repeat(9), 4).joinToString(""))
    }

    private fun open(vararg payload: Pair<String, Any?>) = try { Call.read("places.open", mapOf(*payload), emptySet()) } catch (e: Refusal) { e.code }

    @Test fun anotherPlaceIsOpenedAtAPageOfTheInterfaceOnly() {
        assertEquals(Call.OpenPlace(Place.LOCAL, null), open("id" to "local"))
        assertEquals(Call.OpenPlace(Place.ACCOUNT, "/login?next=%2Fme"), open("id" to "account", "path" to "/login?next=%2Fme"))
        for (path in listOf("", "login", "//b.test", "/\\b.test", "/a b", "https://b.test/", "/api/spaces", "/device/api/spaces", "/../x", "/assets/x.js", "/x\n", 7)) assertEquals("$path", "denied", open("id" to "local", "path" to path))
        for (id in listOf(null, "", "LOCAL", "desk", 1)) assertEquals("denied", open("id" to id))
    }

    @Test fun thePagesOfThisDeviceAreToldOfNoAccount() {
        fun all(place: Place) = Call.listed(place, hasBar = true, hasEngine = true, hasPlaces = true) + Call.listedEvents(place, hasEngine = true, hasPlaces = true)
        val gone = all(Place.ACCOUNT) - all(Place.LOCAL).toSet()
        assertEquals(listOf("account.signIn", "account.renew", "account.reauthenticate", "account.signOut", "account.signOut.keep", "signin.external", "signin.finish", "unsent.changed",
            "copies.list", "copies.set", "copies.export", "account.signOut.export", "account.signOut.everything", "account.signOut.leave", "push.state", "push.enable", "notices.keep", "account.changed", "copies.changed", "notices.changed"), gone)
        assertEquals(emptyList<String>(), all(Place.LOCAL) - all(Place.ACCOUNT).toSet())
        for (name in listOf("engine.request", "places.list", "places.open", "nav.bar", "downloads.state", "reminders.set", "reminders.settings", "nav.open")) assertTrue(name, name in all(Place.LOCAL))
    }

    @Test fun withoutTheEngineOrAStorageOfItsOwnThereIsNoOtherPlace() {
        for (hasEngine in listOf(true, false)) assertEquals(emptyList<String>(), Call.listed(Place.ACCOUNT, hasBar = true, hasEngine, hasPlaces = false).filter { it.startsWith("places.") || it.startsWith("reminders.") })
    }

    private fun of(name: String, vararg payload: Pair<String, Any?>) = try { Call.read(name, mapOf(*payload), emptySet()) } catch (e: Refusal) { e.code }

    @Test fun aListOfRemindersIsTakenWholeOrNotAtAll() {
        val item = mapOf("id" to "a", "at" to "2027-01-15T08:00:00Z", "title" to "A", "body" to "", "path" to "/todos")
        val read = listOf(Reminder("a", 1_800_000_000_000, "A", "", "/todos"))
        assertEquals(Call.SetReminders(read, false), of("reminders.set", "items" to listOf(item)))
        assertEquals(Call.SetReminders(read, true), of("reminders.set", "items" to listOf(item), "ask" to true))
        assertEquals(Call.SetReminders(emptyList(), false), of("reminders.set", "items" to emptyList<Any>(), "ask" to false))
        for (wrong in listOf(of("reminders.set"), of("reminders.set", "items" to listOf(item, item)), of("reminders.set", "items" to emptyList<Any>(), "ask" to 1))) assertEquals("denied", wrong)
    }

    @Test fun thereAreTwoPagesOfTheSystemsForReminders() {
        assertEquals(Call.ReminderSettings(ofTimes = false), of("reminders.settings", "of" to "notices"))
        assertEquals(Call.ReminderSettings(ofTimes = true), of("reminders.settings", "of" to "exact"))
        for (wrong in listOf(null, "", "all", 1)) assertEquals("denied", of("reminders.settings", "of" to wrong))
    }

    /** What is longer is not even read, and the page would wait for an answer for good. */
    @Test fun theLongestListOfRemindersFits() {
        val longest = """{"id":"${"i".repeat(64)}","at":"2027-01-15T08:00:00.000+08:00","title":"${"\\uD83C\\uDF3C".repeat(200)}","body":"${"\\uD83C\\uDF3C".repeat(200)}","path":"${"p".repeat(500)}"},"""
        assertTrue(longest.length * 100 + 200 < Bridge.MOST)
    }

    @Test fun whatWasCopiedIsNotedBesideThePagesOfThisDevice() {
        fun write(method: String, path: String) = try { (Call.read("engine.request", mapOf("method" to method, "path" to path, "size" to 0), emptySet()) as Call.Writes).path } catch (e: Refusal) { e.code }
        assertEquals("/device/local/api/handover/u1", write("PUT", "/device/local/api/handover/u1"))
        for ((method, path) in listOf("DELETE" to "/device/local/api/handover/u1", "PUT" to "/device/local/api/spaces/s", "POST" to "/device/local/api/spaces")) assertEquals("denied", write(method, path))
    }

    @Test fun theNoticesOfTheAccountAreAskedForInItsPlaceAlone() {
        val calls = listOf("push.state", "push.enable", "notices.keep")
        for (has in listOf(true, false)) {
            assertTrue(Call.listed(Place.ACCOUNT, hasBar = has, hasEngine = has, hasPlaces = has).containsAll(calls))
            assertEquals(1, Call.listedEvents(Place.ACCOUNT, has, has).count { it == "nav.open" })
            assertTrue("notices.changed" in Call.listedEvents(Place.ACCOUNT, has, has))
            assertEquals(emptyList<String>(), Call.listed(Place.LOCAL, hasBar = has, hasEngine = has, hasPlaces = has).filter { it in calls } + Call.listedEvents(Place.LOCAL, has, has).filter { it == "notices.changed" })
        }
        assertEquals(Call.PushState, of("push.state"))
        assertEquals(Call.EnablePush, of("push.enable"))
        assertEquals(Call.KeepNotices(setOf("a", "announcement:7")), of("notices.keep", "unread" to listOf("a", "announcement:7", "a")))
        assertEquals(Call.KeepNotices(emptySet()), of("notices.keep", "unread" to emptyList<Any>()))
        for (wrong in listOf(of("notices.keep"), of("notices.keep", "unread" to "a"), of("notices.keep", "unread" to listOf(1)), of("notices.keep", "unread" to List(1001) { "$it" }))) assertEquals("denied", wrong)
        assertEquals(Call.SetReminders(emptyList(), false, "2027-01-15T08:00:00.123Z"), of("reminders.set", "items" to emptyList<Any>(), "asOf" to "2027-01-15T08:00:00.123Z"))
        for (wrong in listOf("", "yesterday", "2027-02-30T08:00:00Z", 5)) assertEquals("denied", of("reminders.set", "items" to emptyList<Any>(), "asOf" to wrong))
    }
}
