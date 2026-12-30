package app.petalbook.android

import android.Manifest
import android.app.Activity
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.RoundedCorner
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowInsetsAnimation
import android.view.WindowInsetsController
import android.view.animation.AnimationUtils
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.Toast
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.roundToInt

/** The page over the whole window, the bar over the page, and what the two tell each other. Of one [place]: [goes] has the window go on with another one, at that path or where it was. */
class Shell(private val activity: Activity, private val root: FrameLayout, val place: Place, private val start: Cover?, private val backChanged: () -> Unit, private val leave: () -> Unit, private val hides: (Boolean) -> Unit,
    private val goes: (Place, String?) -> Unit) {
    private val origin = Origin(BuildConfig.ORIGIN)
    private val entries = try {
        NavEntry.read(activity.assets.open("${Carrier.FOLDER}/navEntries.json").bufferedReader().use { Json.list(it.readText()) }.orEmpty())
    } catch (_: IOException) {
        emptyList()
    }
    private val bridge = Bridge(activity, origin, entries, place, GoEngine.isHere, Places.areThere, { signIn?.carries == true }, ::write, ::answer)
    private val downloads = Downloads.of(activity)
    /** Null: this build does not update itself. */
    private val update = AppUpdates.of(activity)
    private var sheet: DownloadsSheet? = null
    private var saidDownloads: DownloadsState? = null
    private val choosing = Choosing(activity) { look }
    private val arrivals = Arrivals.of(activity)
    private val outgoing = Outgoing.of(activity)
    private val arrived = { sayWaiting() }
    private val message = Message(activity, root)
    private var menu: ChoiceMenu? = null
    /** The menu that was last made, which may still be on its way out. */
    private var lastMenu: ChoiceMenu? = null
    private val menuTurn = MenuTurn()
    private val fieldWait = FieldWait()
    private val forgetting = Forgetting(downloads::isThere, ::forget)
    /** The pages of this device. Null: this build has none. */
    private val local = if (Places.areThere) LocalPages.of(activity) else null
    /** Null: the page is of this device, where nobody signs in. */
    private val signIn: SignIn? = if (place == Place.LOCAL) null else SignIn(activity, origin, Ticker(root), { bridge }, { page.clear() }, { page.askServer() }, ::cameByPage, forgetting::isThere, downloads::dropOthers, { by, then -> page.clearOther(by, then) }, { page.looksAgain() }, ::sayUnsupported, ::sayLate, message::hide)
    /** The account, while the page is not of it. */
    private val behind = if (signIn == null) SignIn.Behind(activity, origin, Ticker(root)) else null
    private val page: WebPage = WebPage(activity, origin, bridge, place, signIn, local, ::openOutside, ::show, ::pageFailed, ::waits, ::sayUnsupported, choosing, { save(it, null) }, { if (signIn != null) forgetting.isAt(it) }, ::signedOut, Ticker(root)::after) { retry.pictured() }
    /** Of both places. Null: as [local]. */
    private val reminders = if (local == null) null else SystemNotices.reminders(activity)
    /** The account's notices, of whichever place the window is. */
    private val pushes = SystemPush.of(activity)
    private val hearsNotices = { main { bridge.send("notices.changed", emptyMap()) } }
    private val firstAsk = FirstAsk(::isAskDue, ::isUncovered, { wait, then -> Ticker(root).after(wait, then) }) { ask {} }
    private val pageClears = WebViewVersion.tellsBars(WebViewVersion.installed?.versionName)

    /** Keeps free around the web view what that cannot keep free itself. */
    private val holder = FrameLayout(activity)
    private var bottomBar = makeBar()
    private var scale = scaleNow()
    private val notices = Presence(Moving.FAILURE_COMES, Moving.FAILURE_GOES, Motion::animates, object : Presence.Window<Notice> {
        override fun comes(view: Notice, timing: Timing) {
            view.alpha = 0f
            view.animate().alpha(1f).setDuration(timing.time).setInterpolator(timing.interpolator())
        }
        override fun goes(view: Notice, timing: Timing, gone: () -> Unit) {
            view.isLeaving = true
            view.isFoundNoLonger()
            holder.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            view.animate().alpha(0f).setDuration(timing.time).setInterpolator(timing.interpolator()).withEndAction(gone)
        }
        override fun remove(view: Notice) {
            view.animate().cancel()
            root.removeView(view)
            holder.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    })
    private val retry = Retry(notices, Notice::busy)

    private var bar = NavBar()
    private var barWasShown = false
    /** The page's step that the bar may go with. */
    private var step: PageStep? = null
    private val barWish = BarWish(Ticker(root)::after) { lay(if (stage.isBusy) BarMove.AT_ONCE else BarMove.SLIDES) }
    private var system = Sides.NONE
    private var keyboard = 0
    private var corners = Corner.NONE to Corner.NONE
    /** What of it lies over the page. */
    private var overPage = 0
    val back = Back(lastBack)
    private var hasLayer = false

    private val motion = KeyboardMotion(Ticker(root)::after) { bridge.send("keyboard", said(it)) }

    private val desk = DeskKeyboard { bridge.send("keyboard.hardware", mapOf("present" to it)) }
    private fun lookForDeskKeyboard() = activity.resources.configuration.run { desk.look(keyboard, hardKeyboardHidden) }

    private fun said(move: KeyboardMove) = listOfNotNull(
        "height" to (move.height / activity.resources.displayMetrics.density).roundToInt(),
        "duration" to move.duration,
        "curve" to (move.curve?.run { listOf(x1, y1, x2, y2) } ?: "system"),
        move.began?.let { "began" to it },
    ).toMap()

    /** How much slower or faster than usual the person has set the system's animations. 0: there are none. */
    private fun animationScale() = Settings.Global.getFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

    /** The keyboard, or the strip of one on the desk, is up. */
    val isTyping get() = keyboard > 0

    private val pictures = Pictures<Bitmap>()
    private val stage: BackStage
    private val camera: Camera
    val gesture: BackGesture
    private var isSeen = true
    private val listener = object : BackGesture.Page {
        override fun backing(phase: String, progress: Float, edge: BackGesture.Edge) =
            bridge.send("nav.backing", mapOf("phase" to phase, "progress" to progress.toDouble(), "edge" to edge.name.lowercase()))
        override fun back(began: Long?) = sendBack(began)
        override fun gone(number: Int) = bridge.send("nav.back.gone", mapOf("n" to number))
        override fun leaveApp() = leave()
        override fun isFree() = backChanged()
    }

    private val kept = KeptLook(activity, place)
    /** From the first frame on, what the page last said. */
    private val fade = Fade(kept.look)
    private var fades = false
    /** What is opened now is drawn with it; what stands goes over to it. */
    val look get() = fade.to

    init {
        root.addView(holder, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        addBar()
        stage = BackStage(activity, root, holder, pictures, { bottomBar }, { look.ground }, ::scrollNow, { camera.isTaking }) {
            gesture.uncovered()
            camera.shootLater()
        }
        camera = Camera(activity, root, pictures, { bottomBar.isUp }, ::scrollNow) { page.view?.takeIf { !stage.isBusy && !hasLayer && keyboard == 0 && !notices.isThere && isSeen && start?.isUp != true } }
        gesture = BackGesture(stage, listener, Ticker(root)) { back.state }
        choosing.clear()
        downloads.hearer = this
        // An account's are hidden until this window has heard who is there.
        if (signIn == null) downloads.showLocal() else downloads.hide()
        downloads.begins = { sayDownload(R.string.download_begins, it) }
        downloads.changed = ::downloadsChanged
        downloads.ended = ::downloadEnded
        arrivals.added = arrived
        paint(look)
        // The window's insets pass on to the web view as they came, the keyboard's too: it tells the page of them. Only what
        // the app keeps free itself is taken out. Of the keyboard the web view counts what is over it, by itself.
        holder.setOnApplyWindowInsetsListener { _, insets ->
            if (pageClears) insets
            else WindowInsets.Builder(insets).setInsets(BARS, android.graphics.Insets.NONE).setDisplayCutout(null).build()
        }
        root.setOnApplyWindowInsetsListener { _, said ->
            val insets = believed(said)
            val bars = insets.getInsets(BARS)
            system = Sides(bars.left, bars.top, bars.right, bars.bottom)
            corners = corner(insets, true) to corner(insets, false)
            val wasTyping = isTyping
            keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            if (wasTyping && !isTyping) camera.shootLater()
            backChanged()
            if (isTyping && !wasTyping) barWish.keyboardComes()
            if (wasTyping && !isTyping) barWish.keyboardGoes(motion.isMoving)
            lay(BarMove.of(wasTyping, isTyping, motion.isMoving))
            motion.covers(overPage)
            insets
        }
        root.setWindowInsetsAnimationCallback(object : WindowInsetsAnimation.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
            private fun isKeyboard(animation: WindowInsetsAnimation) = animation.typeMask and WindowInsets.Type.ime() != 0
            override fun onPrepare(animation: WindowInsetsAnimation) {
                if (isKeyboard(animation)) motion.comes(animation)
            }
            override fun onStart(animation: WindowInsetsAnimation, bounds: WindowInsetsAnimation.Bounds): WindowInsetsAnimation.Bounds {
                if (isKeyboard(animation)) motion.starts((animation.durationMillis * animationScale()).toLong(), animation.interpolator?.let { Curve.of(it::getInterpolation) }, System.currentTimeMillis())
                return bounds
            }
            override fun onProgress(insets: WindowInsets, running: List<WindowInsetsAnimation>) = insets
            override fun onEnd(animation: WindowInsetsAnimation) {
                if (!isKeyboard(animation)) return
                motion.ends(animation)
                if (motion.isMoving) return
                bottomBar.covered()
                if (!isTyping) barWish.keyboardIsGone()
            }
        })
        root.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) resized()
            if (right - left != oldRight - oldLeft) root.post { lay(BarMove.AT_ONCE) }
        }
    }

    /** Of the screen, where the window reaches into it. Before Android 12 the system does not say. */
    private fun corner(insets: WindowInsets, isLeft: Boolean): Corner {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Corner.NONE
        val corner = insets.getRoundedCorner(if (isLeft) RoundedCorner.POSITION_BOTTOM_LEFT else RoundedCorner.POSITION_BOTTOM_RIGHT) ?: return Corner.NONE
        val window = activity.windowManager.currentWindowMetrics.bounds
        return Corner(corner.radius, if (isLeft) corner.center.x else window.width() - corner.center.x, window.height() - corner.center.y)
    }

    /** A keyboard of a height that cannot be is none yet: the right one follows as it stands. */
    private fun believed(insets: WindowInsets): WindowInsets {
        val window = activity.windowManager.currentWindowMetrics.bounds
        val height = insets.getInsets(WindowInsets.Type.ime()).bottom
        if (isKeyboard(height, window.width(), window.height(), activity.resources.displayMetrics.density)) return insets
        return WindowInsets.Builder(insets).setInsets(WindowInsets.Type.ime(), android.graphics.Insets.NONE).build()
    }

    fun open(state: Bundle?, path: String?) {
        // First: it may have to bring a sign-out to its end.
        page.open(state?.getBundle(key(place)), path)
        signIn?.starts()
        newer.forEach { it.hearer = heardNewer }
        behind?.starts()
    }
    /** Beside what [state] has of the other place. */
    fun save(state: Bundle) = state.putBundle(key(place), Bundle().also(page::save))
    fun close() {
        isClosed = true
        unsupported?.setOnDismissListener(null)
        unsupported?.dismiss()
        sheet?.close(atOnce = true)
        left?.dismiss()
        saidNewer?.dismiss()
        newer.forEach { if (it.hearer === heardNewer) it.hearer = null }
        dropMenu()
        message.drop()
        notices.drop()
        // Not if another window has taken its place already.
        if (downloads.hearer === this) {
            downloads.begins = {}
            downloads.changed = {}
            downloads.ended = {}
            choosing.pageGone()
        }
        questionGone()
        if (pushes.front === hearsNotices) pushes.front = null
        if (arrivals.added === arrived) arrivals.added = {}
        signIn?.close()
        behind?.close()
        local?.seen(this, false)
        page.closeForGood()
    }

    /** Whether nothing lies over the app's window. */
    fun inFront(isInFront: Boolean) {
        this.isInFront = isInFront
        signIn?.inFront(isInFront)
        firstAsk.changed()
        offerLeft()
        sayNewer()
    }
    private var isInFront = false

    /** Files of an earlier sign-out that are nowhere else: they are offered until they are saved, each time the app comes to the front. */
    private fun offerLeft() {
        val keeper = signIn?.keeper ?: return
        if (!isInFront || start?.isUp == true || left != null) return
        fun main(work: () -> Unit) = activity.runOnUiThread { if (!activity.isDestroyed) work() }
        keeper.isLeft { isLeft -> main {
            if (!isLeft || !isInFront || left != null) return@main
            var isSaving = false
            left = Card(activity, look, R.string.left_unsaved, waits = false, R.string.save_files, act = {
                isSaving = true
                keeper.saveLeft { outcome -> main {
                    left = null
                    if (outcome == FileSaver.Outcome.FAILED) Toast.makeText(activity, activity.words.getText(R.string.not_saved), Toast.LENGTH_LONG).show()
                    offerLeft()
                } }
            }) { if (!isSaving) left = null }.apply {
                setCanceledOnTouchOutside(false)
                show()
            }
        } }
    }
    /** While it is there, or the files are being saved. */
    private var left: Card? = null

    /** What is on this device was made by a newer version of the app, and no page says so: of the account only over its own page, and of the pages of this device over both. */
    private val newer get() = listOfNotNull(signIn?.keeper?.newer, local?.newer)
    private val heardNewer = { main(::sayNewer) }
    private var saidNewer: Card? = null

    /** Says so. There is nothing to press for it but "Close": only an update of the app helps, and the server's pages go on without what is here. */
    private fun sayNewer() {
        if (place == Place.LOCAL) {
            // Nothing can be shown here, and the page has no way out of it. The other place opens as always, and says it.
            if (local?.isNewer != true || isGoing || !isSeen) return
            isGoing = true
            return goes(Place.ACCOUNT, null)
        }
        if (!isInFront || start?.isUp == true || isGoing || saidNewer != null) return
        // Of each, so that it is not said a second time.
        if (newer.count { it.take() } == 0) return
        saidNewer = Card(activity, look, R.string.saved_by_newer, waits = false, R.string.close) {
            saidNewer = null
            // The same of the other place, that came while this was read.
            newer.forEach { it.take() }
        }.apply { show() }
    }

    /** The app is in front, or no longer. */
    fun seen(seen: Boolean) {
        isSeen = seen
        page.isSeen = seen
        bridge.send("app.state", mapOf("active" to seen))
        // One may have come or gone meanwhile.
        if (seen) lookForDeskKeyboard()
        signIn?.run {
            keeper?.seen(this, seen)
            if (seen) this.seen() else left()
        }
        behind?.seen(seen)
        local?.seen(this, seen)
        if (seen) {
            sayWaiting()
            outgoing.sweepOld()
        }
        // Android may have lost the alarm, as when the app was stopped by hand, or notices be allowed now.
        if (seen) reminders?.look()
        // What the server says while the account's page is in front that shows. The pages of this device cannot, and there the system does.
        if (seen && signIn != null) pushes.front = hearsNotices else if (pushes.front === hearsNotices) pushes.front = null
        if (seen) unsaid?.let { one -> if (downloads.list.any { it.id == one.id && !it.isSeen }) downloadEnded(one) }
        if (seen) unsaid = null
        if (seen) {
            gesture.cameBack()
            return camera.shootLater()
        }
        dropMenu()
        fieldWait.forget()
        // It must not be lost when the system ends the app a moment later.
        signIn?.keep()
        back.forget()
        gesture.left()
        backChanged()
        pictures.drop()
    }

    /** The system is short of memory. */
    fun makeRoom() = pictures.drop()

    private fun resized() {
        dropMenu()
        gesture.resized()
        bottomBar.settle()
        pictures.drop()
        camera.shootLater()
    }

    /** The window was turned, split or folded, or the system's look, language or text size changed. The page stays. */
    fun configured() {
        lookForDeskKeyboard()
        sheet?.close(atOnce = true)
        resized()
        if (scale != scaleNow()) {
            scale = scaleNow()
            root.removeView(bottomBar)
            bottomBar = makeBar()
            addBar()
            bottomBar.set(bar)
        } else bottomBar.name()
        page.sizeText()
        turn()
        if (notices.shown != null) sayFailed(retry::redrawn) else notices.drop()
        lay(BarMove.AT_ONCE)
    }

    // ---- The page

    private fun show(view: WebView) {
        holder.removeAllViews()
        view.setBackgroundColor(look.ground)
        holder.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.requestApplyInsets()
        documentStarts()
        lay(BarMove.AT_ONCE)
    }

    /** What the document before asked for no longer holds; the new one says anew what the bar shows. */
    private fun documentStarts() {
        isThere = false
        bar = NavBar()
        barWasShown = false
        step = null
        bottomBar.settle()
        barWish.forget()
        bottomBar.set(bar)
        hasLayer = false
        start?.pageBegins()
        back.documentStarts()
        gesture.documentStarts()
        pictures.clear()
        choosing.pageGone()
        downloads.pageGone()
        menuTurn.forget()
        fieldWait.forget()
        // What it offers came from the document that is gone.
        dropMenu()
        hides(false)
        backChanged()
    }

    /** A mark over the empty page, if it takes that long. At a start it is under the picture of the start. */
    private fun waits(isWaiting: Boolean) {
        waitMark?.let(root::removeView)
        waitMark = null
        if (!isWaiting) return
        val side = (WAIT_MARK * activity.resources.displayMetrics.density).roundToInt()
        waitMark = ProgressBar(activity).apply {
            indeterminateTintList = ColorStateList.valueOf(look.accent)
            visibility = View.INVISIBLE
            postDelayed({ visibility = View.VISIBLE }, Motion.PATIENCE)
        }.also { root.addView(it, root.indexOfChild(holder) + 1, FrameLayout.LayoutParams(side, side, Gravity.CENTER)) }
    }
    private var waitMark: ProgressBar? = null

    private fun pageFailed() {
        holder.removeAllViews()
        documentStarts()
        lay(BarMove.AT_ONCE)
        sayFailed(retry::failed)
    }

    /** The mark of the start leaves, or has gone. */
    fun startChanged() {
        paint(activity, look, start)
        if (start?.isUp == true) return
        firstAsk.changed()
        camera.shootLater()
        offerLeft()
        sayNewer()
    }

    /** What the page has painted is not on the screen yet: the web view says when it is in its next picture. */
    private fun pageIsThere() {
        val start = start?.takeIf { it.isUp } ?: return
        val view = page.view ?: return
        view.postVisualStateCallback(0, object : WebView.VisualStateCallback() {
            override fun onComplete(id: Long) { whenDrawn(view, PICTURES) { if (view === page.view) start.pageIsThere() } }
        })
    }

    /** After the next picture. A page's first ones can take long, and what fades meanwhile would be gone at once: so after one that did not, or after [most]. */
    private fun whenDrawn(view: WebView, most: Int, then: () -> Unit) {
        val asked = SystemClock.uptimeMillis()
        view.viewTreeObserver.registerFrameCommitCallback {
            view.post { if (most > 1 && SystemClock.uptimeMillis() - asked > SLOW) whenDrawn(view, most - 1, then) else then() }
        }
        view.invalidate()
    }

    private fun sayFailed(show: (Notice) -> Unit) {
        start?.pageIsThere()
        val notice = Notice(activity, look, R.string.failed_title, R.string.failed_text, R.string.try_again) {
            retry.press { page.openAgain() }
        }
        root.addView(notice)
        show(notice)
        // The page that is tried under it is not there yet for a screen reader either.
        holder.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        root.requestApplyInsets()
    }

    /** Somebody has signed in by the page, so a sign-in that came back too late is nothing to them either. */
    private fun cameByPage() {
        message.hide()
        forgetting.somebodyElse()
    }

    /** Also of a sign-out that the page made itself, or that an earlier start was ended in. */
    private fun signedOut() {
        firstAsk.left()
        outgoing.clear()
        reminders?.clear(Place.ACCOUNT)
        forgetting.signedOut()
    }

    private fun forget(what: OfPerson) = when (what) {
        OfPerson.OVER_PAGE -> gesture.resized()
        OfPerson.PICTURES -> pictures.drop()
        OfPerson.MENU -> {
            dropMenu()
            fieldWait.forget()
        }
        OfPerson.SHEET -> sheet?.close(atOnce = true) ?: Unit
        OfPerson.MESSAGE -> message.forget()
        OfPerson.DOWNLOADS -> {
            unsaid = null
            downloads.clear()
        }
        OfPerson.CHOICE -> choosing.pageGone()
    }

    private var unsupported: Card? = null

    private fun sayUnsupported() {
        if (unsupported?.isShowing == true) return
        unsupported = Card(activity, look, R.string.sign_in_unsupported, false, android.R.string.ok) { page.stayed() }.apply { show() }
    }

    /** Not before the window has its size: the app may have been started for this. */
    private fun sayLate() { root.post { if (isSeen) message.show(R.string.sign_in_late, "", android.R.string.ok, look) {} } }

    private fun openOutside(url: String) { start(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }

    /** `update.store`: by the app's own name, and by nothing that a page or a server says. In the store's app, or on its pages where that is missing or off. */
    private fun openStore() {
        val of = "details?id=${activity.packageName}"
        if (!start(Intent(Intent.ACTION_VIEW, Uri.parse("market://$of")).setPackage(STORE)) && !start(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/$of")))) throw Refusal.failed()
    }

    /** False: there is no app for it, or one that does not let itself be opened from here. */
    private fun start(intent: Intent) = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    // ---- Files

    fun answered(request: Int, result: Int, data: Intent?) = signIn?.answered(request, result, data) == true || choosing.answered(request, result, data)

    private fun save(url: String, name: String?) = try { files().fetch(url, name) } catch (_: Refusal) {}

    /** Of somebody who has just signed out nothing new is taken. */
    private fun files() = if (page.isClearing) throw Refusal.denied() else downloads

    private fun downloadsChanged() {
        sheet?.fill()
        val state = DownloadsState.of(downloads.list)
        if (state == saidDownloads) return
        saidDownloads = state
        bridge.send("downloads.changed", state.toMap())
    }

    /** Ended while the app was not in front. */
    private var unsaid: Download? = null

    /** Said in any case, with a way to the list: not every page has the icon. */
    private fun downloadEnded(one: Download) {
        if (!isSeen) unsaid = one
        else if (sheet != null) downloads.seen() else sayDownload(if (one.state == Download.State.DONE) R.string.download_done else R.string.download_failed, one)
    }

    private fun sayDownload(words: Int, one: Download) {
        if (isSeen && sheet == null) message.show(words, one.name, R.string.show, look, ::showDownloads)
    }

    private fun showDownloads() {
        sheet?.let { return it.close() }
        if (downloads.list.isEmpty()) return
        message.hide()
        sheet = DownloadsSheet(activity, downloads, look, { lend(it, Intent(Intent.ACTION_VIEW)) }, { lend(it, Intent(Intent.ACTION_SEND)) }) { sheet = null }
        downloads.seen()
    }

    /** Gives another app the right to read this one file. */
    private fun lend(one: Download, intent: Intent) {
        val file = one.file?.let(Uri::parse)?.takeIf { Saved.name(activity.contentResolver, it) != null } ?: return say(R.string.file_moved)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).clipData = ClipData.newRawUri(null, file)
        if (intent.action == Intent.ACTION_SEND) start(outgoing.chooser(intent.setType(one.type).putExtra(Intent.EXTRA_STREAM, file)))
        else if (!start(intent.setDataAndType(file, one.type))) say(R.string.no_app)
    }

    private fun say(words: Int) = Toast.makeText(activity, activity.words.getText(words), Toast.LENGTH_LONG).show()

    // ---- Sharing

    /** `share.waiting`: a hint, so that the page asks. */
    private fun sayWaiting() = arrivals.count { if (it > 0 && !isClosed) bridge.send("share.waiting", mapOf("count" to it)) }

    /** `share.open`: once the system's sheet is open. */
    private fun share(call: Call.ShareOpen): Bridge.Later {
        if (!isSeen) throw Refusal.denied()
        val later = Bridge.Later()
        val asks = bridge.document
        // One at a time: the page stands ready for it until the answer.
        val shown = if (call.pdf == null) null else page.view?.takeIf { Pdf.isHere && !isPrinting } ?: throw Refusal.failed()
        val opens = { result: Result<Intent> -> main {
            if (shown != null) {
                isPrinting = false
                shown.setBackgroundColor(look.ground)
            }
            result.fold({
                // Fetching takes a while: not over another page, nor over another app.
                if (bridge.document !== asks || page.isClearing) later.refuse(Refusal.failed())
                else if (!isSeen) later.refuse(Refusal.denied())
                else if (start(it)) later.answer(null) else later.refuse(Refusal.failed())
            }, { later.refuse(it as? Refusal ?: Refusal.failed()) })
        } }
        if (shown == null) outgoing.sheet(place, call, opens) else {
            isPrinting = true
            // What the print layout leaves open, the margins of the paper, shows what is behind the page: white, in the dark too.
            shown.setBackgroundColor(Color.WHITE)
            outgoing.pdf(shown, call, opens)
        }
        return later
    }
    private var isPrinting = false

    // ---- The menu of an entry of the bar

    /** Under a bar that is not there nothing can stand, and the page draws its own. */
    private fun choose(call: Call.Choose): Any {
        if (!isSeen || !menuTurn.isWanted(SystemClock.uptimeMillis())) return mapOf("id" to null)
        val anchor = bottomBar.entry(call.entry)?.takeIf { bottomBar.isUp } ?: throw menuFailed()
        closeMenu()
        lateinit var new: ChoiceMenu
        new = ChoiceMenu(activity, look, anchor.contentDescription, call.choices, anchor, bottomBar, { choice ->
            // The window goes first: the page may want the keyboard, which only the window in front gets.
            menu = null
            bottomBar.holds(null)
            new.close()
            // The page can enter a field only in a view that has the focus, which one that was never touched has not.
            page.view?.requestFocus()
            fieldWait.chosen(SystemClock.uptimeMillis())
            menuTurn.ends(choice.id)
        }) {
            if (menu === new) {
                menu = null
                bottomBar.holds(null)
                menuTurn.ends(null)
            }
        }
        if (!new.show()) throw menuFailed()
        menu = new
        lastMenu = new
        bottomBar.holds(call.entry)
        val later = Bridge.Later()
        menuTurn.begins { later.answer(mapOf("id" to it)) }
        return later
    }

    private fun menuFailed() = Refusal.failed().also { menuTurn.failed() }

    /** Only while the web view itself says that it is in a field: without one there is no keyboard. */
    private fun showKeyboard() {
        val view = page.view?.takeIf { isSeen } ?: return fieldWait.forget()
        val isInField = view.hasWindowFocus() && view.isFocused && view.onCheckIsTextEditor()
        when (fieldWait.step(SystemClock.uptimeMillis(), isTyping, isInField)) {
            FieldWait.Step.END -> return
            FieldWait.Step.ASK -> activity.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
            FieldWait.Step.LOOK_AGAIN -> Unit
        }
        view.postDelayed(::showKeyboard, FieldWait.LOOKS)
    }

    private fun closeMenu() { menu?.close() }
    private fun dropMenu() {
        closeMenu()
        lastMenu?.drop()
        lastMenu = null
    }

    // ---- What the page asks for

    /** `engine.request`: to the engine of the page's place, but for what an account's page notes beside the pages of this device. */
    private fun write(asked: Bridge.Written): Bridge.Later = asked.head.run {
        val noted = Route.ofLocal(path)
        if (noted == null && signIn != null) return signIn.writes(asked)
        if (local == null) throw Refusal.unsupported()
        if (noted != null && signIn == null) throw Refusal.denied()
        Bridge.answered(::main) { local.write(method, noted ?: path, headers, asked.body, ofAccount = noted != null, it) }
    }

    private var isClosed = false
    private fun main(work: () -> Unit) = activity.runOnUiThread { if (!isClosed && !activity.isDestroyed) work() }

    /** `places.list` */
    private fun places(): Bridge.Later {
        val later = Bridge.Later()
        asking.execute {
            val isUsed = local?.isUsed == true
            val isSomebody = SignIn.isSomebodyThere(activity.applicationContext, origin)
            // Who that is the app knows by an id alone, and the page has words for an account without a name.
            main { later.answer(listOf(Place.LOCAL to isUsed, Place.ACCOUNT to isSomebody).map { (place, used) -> mapOf("id" to place.id, "kind" to place.id, "name" to "", "used" to used) }) }
        }
        return later
    }

    /** `places.open`: the pages of this device have to open before the window leaves the account's. */
    private fun open(call: Call.OpenPlace, ofNotice: Boolean = false): Any? {
        if (call.place == place) return null
        // What a sign-out has still to take away goes with the page that is there.
        if (!isSeen || isGoing || page.isClearing) throw Refusal.failed()
        isGoing = true
        if (call.place == Place.ACCOUNT) {
            local?.fold()
            goes(call.place, call.path)
            return null
        }
        val later = Bridge.Later()
        local?.open { result -> main {
            result.fold({
                later.answer(null)
                goes(call.place, call.path)
            }) {
                isGoing = false
                val isNewer = (it as? Engine.Fault)?.word == Newer.WORD
                // The page has the words for it, but it has not asked for a notice that was tapped.
                if (isNewer && ofNotice) local.newer.found()
                later.refuse(if (isNewer) Refusal.newer() else Refusal.failed())
            }
        } } ?: throw Refusal.unsupported()
        return later
    }
    /** On the way to the other place, which this window is then not of any more. */
    var isGoing = false
        private set

    // ---- Reminders

    /** `reminders.set` */
    private fun remind(call: Call.SetReminders): Bridge.Later {
        val reminders = reminders ?: throw Refusal.unsupported()
        // Of somebody who has just signed out nothing comes back.
        if (page.isClearing) throw Refusal.denied()
        val later = Bridge.Later()
        // Nobody can answer a question that they do not see.
        reminders.set(place, call.items, call.asOf, if (call.asks && isSeen) ::ask else null) { result -> main {
            result.fold({ later.answer(mapOf("notices" to it.notices.name.lowercase(), "exact" to it.isExact)) }, { later.refuse(it as? Refusal ?: Refusal.failed()) })
        } }
        return later
    }

    private fun ask(gone: () -> Unit) = activity.runOnUiThread {
        if (isClosed || !isSeen || Build.VERSION.SDK_INT < 33) return@runOnUiThread gone()
        asks += gone
        // The one question stands already, for whichever of the two asked first.
        if (asks.size > 1) return@runOnUiThread
        SystemNotices(activity).asks()
        activity.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), SystemNotices.QUESTION)
    }

    /** Android 13 has the question. It is of no use where the build keeps no reminders and no notice of the account can come. */
    private fun isAskDue() = Build.VERSION.SDK_INT >= 33 && (reminders != null || pushes.isPossible) &&
        SystemNotices(activity).run { !isAsked && ofApp() == Standing.UNASKED }

    /** Nothing lies over the page: a dialog of the app's or of the system's takes the window's focus. */
    private fun isUncovered() = isSeen && isInFront && !isClosed && !isGoing && !page.isClearing && start?.isUp != true && !hasLayer && !notices.isThere && activity.hasWindowFocus()

    /** The window has the focus, or no longer. */
    fun focused() = firstAsk.changed()

    /** Who waits for the system's question about notices, which stands. */
    private var asks = emptyList<() -> Unit>()
    fun questionGone() {
        val waiting = asks
        asks = emptyList()
        waiting.forEach { it() }
        // Allowed for a reminder it is allowed for the account's notices too.
        if (waiting.isNotEmpty()) pushes.look()
    }

    /** `push.enable` */
    private fun enablePush(): Bridge.Later {
        if (signIn == null) throw Refusal.unsupported()
        if (!isSeen || page.isClearing) throw Refusal.denied()
        val later = Bridge.Later()
        var isSaid = false
        val says = {
            if (!isSaid) later.answer(mapOf("state" to pushes.state()))
            isSaid = true
        }
        if (!pushes.isPossible) return later.also { says() }
        val goesOn = {
            // The server may take its time. What it says later the page hears with the next `push.state`.
            root.postDelayed({ main(says) }, ENABLES)
            pushes.enable { main(says) }
        }
        if (SystemNotices(activity).ofApp() == Standing.UNASKED) ask(goesOn) else goesOn()
        return later
    }

    /** The page has said that it has something to show, and so listens. */
    private var isThere = false

    /** A notice was tapped: its to-do's place, at its page. A page that is up goes there by itself. */
    fun follow(to: Place, path: String) {
        if (to != place) try { open(Call.OpenPlace(to, path), ofNotice = true) } catch (_: Refusal) {}
        else if (page.isClearing) return
        else if (isThere && page.view != null) bridge.send("nav.open", mapOf("path" to path))
        else page.open(null, path)
    }

    private fun account() = signIn ?: throw Refusal.unsupported()
    private fun updater() = update ?: throw Refusal.unsupported()

    fun updateChanged() { update?.let { bridge.send("update.changed", it.state) } }
    fun sayUpdate(words: Int, name: String, action: Int, act: () -> Unit) { if (isSeen) message.show(words, name, action, look, act) }

    /** Where the page is, for the version that comes next. */
    val path get() = page.path

    private fun answer(call: Call): Any? {
        when (call) {
            Call.Info -> return listOfNotNull(
                "app" to BuildConfig.VERSION_NAME, "bridge" to GoEngine.BRIDGE, "os" to "android", "channel" to Origin.channel(BuildConfig.DEBUG, BuildConfig.OFFICIAL),
                if (GoEngine.isHere) "engine" to BuildConfig.ENGINE else null,
            ).toMap()
            Call.Starts -> {
                documentStarts()
                firstAsk.left()
                signIn?.documentStarts()
                desk.documentStarts()
                lookForDeskKeyboard()
                if (overPage > 0) bridge.send("keyboard", said(KeyboardMove(overPage)))
                return lay(BarMove.AT_ONCE, tell = false)
            }
            Call.OpenStore -> if (!isSeen || page.isClearing) throw Refusal.denied() else update?.lead(activity) ?: openStore()
            Call.UpdateState -> return updater().state
            Call.UpdateCheck -> return Bridge.Later().also { later -> updater().run { check { main { later.answer(state) } } } }
            Call.UpdateDownload -> return updater().run {
                download()
                state
            }
            // It takes the page's place at once, so nothing may lie between the press and it.
            Call.UpdateRestart -> if (!isSeen || !isInFront || page.isClearing || !updater().restart(activity)) throw Refusal.denied()
            Call.AskDownloads -> return DownloadsState.of(downloads.list).also { saidDownloads = it }.toMap()
            Call.ShowDownloads -> if (isSeen) showDownloads() else throw Refusal.denied()
            is Call.ShareOpen -> return share(call)
            Call.ShareList -> return Bridge.Later().also { later ->
                arrivals.list(place) { result -> main { result.fold({ later.answer(mapOf("items" to it)) }, { later.refuse(Refusal.failed()) }) } }
            }
            is Call.ShareDone -> return Bridge.Later().also { later ->
                arrivals.done(call.id) { result -> main { result.fold({ later.answer(null) }, { later.refuse(Refusal.failed()) }) } }
            }
            is Call.Fetch -> files().fetch(call.url, call.name)
            is Call.FileBegins -> return files().begin(call.name, call.type, call.size)
            is Call.FilePart -> files().part(call.file, call.bytes)
            is Call.FileEnds -> files().end(call.file, call.isWhole)
            is Call.SignsIn -> return account().begin(call.again)
            Call.Renew -> return account().renew()
            Call.Finish -> return account().finish()
            is Call.GoOutside -> return if (isSeen) account().goOutside(call.way) else throw Refusal.denied()
            is Call.SignOut -> return account().signOut(call.keep, call.changes, page::clearSoon)
            Call.ListCopies -> return account().ofCopies(EngineKeeper::list) { all -> all.map { mapOf("space" to it.space, "state" to it.state, "unsent" to it.unsent) } }
            is Call.SetCopy -> return account().ofCopies<Unit>({ set(call.space, call.keep, call.sure, it) }) { null }
            is Call.ExportCopy -> return if (isSeen) account().ofCopies<Unit>({ export(call.space, it) }) { null } else throw Refusal.denied()
            // Nothing is taken away unasked: the page says with the sign-out what is to become of them.
            is Call.Unsent -> {}
            // The bridge keeps it itself.
            is Call.Body, is Call.Writes, is Call.WritePart -> throw Refusal.denied()
            // For updates of the interface, which there are none of yet. Of the start it says nothing.
            Call.Ready -> {}
            Call.Shown -> {
                isThere = true
                pageIsThere()
            }
            Call.FieldEntered -> if (fieldWait.entered(SystemClock.uptimeMillis())) showKeyboard()
            Call.StorageCleared -> {
                account().cleared()
                page.isCleared()
            }
            is Call.SessionSaid -> account().heard(call.isOver, call.why)
            Call.ListPlaces -> return places()
            is Call.OpenPlace -> return open(call)
            is Call.SetReminders -> return remind(call)
            Call.PushState -> {
                account()
                return mapOf("state" to pushes.state())
            }
            Call.EnablePush -> return enablePush()
            is Call.KeepNotices -> {
                account()
                pushes.keep(call.unread)
                // Only the page of somebody signed in says what is unread.
                firstAsk.signedIn()
            }
            is Call.ReminderSettings -> {
                if (!isSeen) throw Refusal.denied()
                if (!start(SystemNotices.settings(activity, call.ofTimes) ?: throw Refusal.denied())) throw Refusal.failed()
            }
            is Call.OpenOutside -> if (origin.place(call.url) == Origin.Place.OUTSIDE) openOutside(call.url) else throw Refusal.denied()
            is Call.SetTheme -> choose(call.theme)
            is Call.SetLanguage -> if (Words.keep(activity, call.tag)) worded()
            is Call.SetColors -> {
                kept.palette = call.palette
                turn()
            }
            is Call.SetBack -> {
                back.said(call.state)
                backChanged()
            }
            is Call.Layers -> {
                hasLayer = call.open
                firstAsk.changed()
                barWish.layer(call.open)
                if (!hasLayer) camera.layerGoes()
            }
            is Call.Page -> {
                barWish.isOn(call.page.key)
                val isOther = pictures.page(call.page)
                val longest = (call.slide?.pace ?: Pace.USUAL).longest
                if (isOther) {
                    closeMenu()
                    gesture.slides(longest)
                }
                camera.isElsewhere(isOther, slides = longest.takeIf { !gesture.isWaiting })
                // Under a picture of ours no page slides.
                if (isOther) step = call.slide?.takeIf { !stage.isBusy }?.let {
                    val now = SystemClock.uptimeMillis()
                    // The page counts by the clock on the wall.
                    PageStep(it.opens, now - (System.currentTimeMillis() - it.began), now, it.pace)
                }
                hides(call.page.isPrivate)
            }
            is Call.Choose -> return choose(call)
            is Call.BackDone -> gesture.answered(call.number, call.arrived)
            is Call.WentBack -> back.took(call.press)
            is Call.MissedBack -> {
                back.missed(call.press)
                gesture.lost(call.press)
            }
            is Call.Bar -> {
                val first = !barWasShown
                // A page with the bar and one without it keep another room free. For a dialog or the settings the page stays.
                val withPage = bar.room != null && call.bar.room != null && bar.room != call.bar.room && step?.isOver(SystemClock.uptimeMillis()) == false
                bar = call.bar
                if (!bar.canCreate) closeMenu()
                barWish.says(bar.visible)
                if (bar.visible) barWasShown = true
                bottomBar.set(bar)
                lay(if (first || stage.isBusy) BarMove.AT_ONCE else BarMove.asked(bar.visible, motion.isMoving, isTyping, withPage))
            }
        }
        return null
    }

    // ---- The edges and the bar

    private fun makeBar() = BottomBar(activity, entries) {
        // The press was on its way as the menu came up. To the page it would close what the app still shows.
        val asks = it.id == BottomBar.NEW
        val wasOpen = menuTurn.isOpen
        closeMenu()
        if (wasOpen && asks) return@BottomBar
        if (!menuTurn.presses(asks && bar.canCreate, SystemClock.uptimeMillis())) return@BottomBar
        gesture.pressed()
        bridge.send("nav.select", mapOf("id" to it.id))
    }
    private fun scaleNow() = activity.resources.configuration.run { densityDpi to fontScale }

    private fun addBar() {
        root.addView(bottomBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, bottomBar.room, android.view.Gravity.BOTTOM))
        bottomBar.paint(fade.at(AnimationUtils.currentAnimationTimeMillis()))
    }

    private fun lay(move: BarMove, tell: Boolean = true): Insets {
        val window = Window(root.width, activity.resources.displayMetrics.density, system, keyboard, pageClears)
        val edges = Edges.of(window, bar.copy(visible = barWish.isWanted), bottomBar.room, barWasShown)
        overPage = edges.keyboard
        edges.padding.run { holder.setPadding(left, top, right, bottom) }
        bottomBar.keepClear(system, edges.underBar, corners)
        bottomBar.isCovered = edges.isBarCovered
        val editing = if (isTyping) (EDITING * activity.resources.displayMetrics.density).roundToInt() else 0
        message.keepClear(system.copy(bottom = maxOf(system.bottom, keyboard) + editing + if (edges.showsBar && !edges.isBarCovered) bottomBar.room else 0))
        bottomBar.show(edges.showsBar && entries.isNotEmpty() && root.width > 0, move, step) { page.view?.isDirty == true }
        if (!bottomBar.isUp || edges.isBarCovered) closeMenu()
        if (tell && root.width > 0) bridge.tell(edges.insets)
        return edges.insets
    }

    // ---- The language

    /** The page has another language than the words that stand. */
    private fun worded() {
        bottomBar.name()
        message.hide()
        sheet?.close(atOnce = true)
        if (notices.shown != null) sayFailed(retry::redrawn)
        // The channels of the notices get their new names.
        reminders?.look()
        pushes.look()
    }

    // ---- Light and dark, and the colors of the palette

    private fun choose(theme: Theme) {
        kept.theme = theme
        tellTheme()
        turn()
    }

    /** The system keeps it, so that it is right from the start of the next time on. With another place it is another one. */
    fun tellTheme() {
        if (Build.VERSION.SDK_INT >= 31) activity.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (kept.theme) {
                Theme.LIGHT -> UiModeManager.MODE_NIGHT_NO
                Theme.DARK -> UiModeManager.MODE_NIGHT_YES
                Theme.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }

    /**
     * The page has said another theme or palette, or the system's look changed: what stands goes over to the new colors as the
     * page does, and at once where the system's animations are off or nobody sees it.
     */
    private fun turn() {
        val to = kept.look
        if (to == fade.to) return
        fade.go(to, AnimationUtils.currentAnimationTimeMillis(), isSeen && Motion.animates())
        // Of pages in the colors before.
        pictures.drop()
        if (!fades) step()
    }

    private fun step() {
        val now = AnimationUtils.currentAnimationTimeMillis()
        paint(fade.at(now))
        fades = !fade.isOver(now)
        if (fades) root.postOnAnimation(::step) else camera.shootLater()
    }

    private fun paint(look: Look) {
        paint(activity, look, start)
        root.setBackgroundColor(look.ground)
        // Where the app keeps the edges free the page's ground is the holder's, also while it is moved.
        holder.setBackgroundColor(look.ground)
        page.view?.setBackgroundColor(look.ground)
        bottomBar.paint(look)
        notices.shown?.paint(look)
        message.paint(look)
    }

    // ---- Back

    private fun sendBack(began: Long?): Int {
        fieldWait.forget()
        val press = back.press(System.currentTimeMillis())
        lastBack = press.number
        // A page that hangs must not hold the person.
        root.postDelayed({
            if (back.isStuck(press)) {
                gesture.reset()
                leave()
            }
        }, Back.APP)
        bridge.goBack(press.number, press.until, began)
        return press.number
    }

    private fun scrollNow() = page.view?.takeIf { it.canScrollVertically(1) || it.canScrollVertically(-1) }.let { view ->
        pictures.standsAt(view?.run { (scrollY / resources.displayMetrics.density).roundToInt() })
    }

    /** The touch has stayed where it came down. */
    private var isTap = false
    private var downAt = 0f to 0f
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop

    /** A touch anywhere in the window, before anything has it. */
    fun touched(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gesture.down()
                fieldWait.forget()
                isTap = true
                downAt = event.x to event.y
                // What a press opens comes after it: this is the page as it is left.
                if (!gesture.isJustTapped()) camera.shoot()
            }
            MotionEvent.ACTION_MOVE -> if (hypot(event.x - downAt.first, event.y - downAt.second) > slop) isTap = false
            MotionEvent.ACTION_UP -> gesture.up(isTap)
            MotionEvent.ACTION_CANCEL -> gesture.taken()
        }
    }

    companion object {
        /** Also over a window that is made anew. */
        private var lastBack = 0
        /** The app of the store. No other gets to say that it is one. */
        private const val STORE = "com.android.vending"
        /** In what the system keeps of the window. */
        private fun key(place: Place) = if (place == Place.LOCAL) "page-local" else "page"
        /** Takes over what [from] has of the pages, of both places. */
        fun keep(from: Bundle, into: Bundle) = Place.entries.map(::key).forEach { key -> from.getBundle(key)?.let { into.putBundle(key, it) } }

        /** Asks the disk and the keystore. */
        private val asking = Executors.newSingleThreadExecutor()
        /** The web's bar over the keyboard, in dp. */
        private const val EDITING = 56
        /** So long the page waits for the server that is to take the address. */
        private const val ENABLES = 10_000L
        private const val PICTURES = 4
        /** In dp. */
        private const val WAIT_MARK = 32
        /** For one picture, in milliseconds. */
        private const val SLOW = 100L
        private val BARS = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()

        /** [start]: what may lie over that ground. */
        fun paint(activity: Activity, look: Look, start: Cover?) {
            activity.window.setBackgroundDrawable(ColorDrawable(look.ground))
            val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            activity.window.insetsController?.setSystemBarsAppearance(if (look.dark || start?.isGround == true) 0 else dark, dark)
        }
    }
}
