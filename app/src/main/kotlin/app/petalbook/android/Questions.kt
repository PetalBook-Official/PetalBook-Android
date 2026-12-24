package app.petalbook.android

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

/**
 * The page's `alert`, `confirm` and `prompt`, in place of the web view's own dialogs, which show an address. However one goes,
 * the page gets an answer: it stands still until then.
 */
class Questions(private val activity: Activity, private val ground: () -> Ground, /** The page's. Null: not known yet. */ private val language: () -> String?) {
    private class Open(val question: Question, val reply: Reply, val dialog: Dialog, val field: EditText?, val look: List<Any>, val arrange: () -> Unit)
    private var open: Open? = null

    fun ask(question: Question, reply: Reply) {
        close()
        // There is no window any more to ask in.
        if (activity.isFinishing || activity.isDestroyed) return reply.no()
        show(question, reply)
    }

    /** The page, its process or the window goes. */
    fun close() {
        val open = open ?: return
        this.open = null
        open.dialog.dismiss()
        open.reply.no()
    }

    /** The window has another size or look. The question stays, with what was typed. */
    fun configured() {
        val before = open ?: return
        // Turned or split: the same dialog, and the keyboard goes on with the word that is being typed.
        if (before.look == lookNow()) return before.arrange()
        open = null
        before.dialog.dismiss()
        show(before.question.copy(typed = before.field?.text?.toString().orEmpty()), before.reply)
    }

    private fun lookNow() = listOf(ground().dark, activity.resources.displayMetrics.density, activity.resources.configuration.fontScale)

    private fun show(question: Question, reply: Reply) {
        val dialog = Dialog(activity)
        val look = Look.of(ground().dark)
        val words = words()
        fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()
        fun shape(color: Int, corner: Int, line: Int = 0) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(corner).toFloat()
            if (line != 0) setStroke(dp(1), line)
        }
        val field = if (!question.hasField) null else EditText(activity).apply {
            setText(question.typed)
            selectAll()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(look.text)
            highlightColor = look.brand and 0x00FFFFFF or 0x40000000
            for (part in listOf(textCursorDrawable, textSelectHandle, textSelectHandleLeft, textSelectHandleRight)) part?.setTint(look.brand)
            minHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = shape(0, 8, look.line)
        }
        val yes = { reply.yes(field?.text?.toString().orEmpty()); dialog.dismiss() }
        // The keyboard's own button, or Enter on one that is plugged in.
        field?.setOnEditorActionListener { _, action, key ->
            (action == EditorInfo.IME_ACTION_DONE || key?.action == KeyEvent.ACTION_DOWN).also { if (it) yes() }
        }

        fun button(word: Int, text: Int, color: Int, line: Int, act: () -> Unit) = Button(activity).apply {
            setText(words.getText(word))
            isAllCaps = false
            stateListAnimator = null
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(text)
            minWidth = dp(80)
            minimumWidth = dp(80)
            minHeight = dp(48)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = RippleDrawable(ColorStateList.valueOf(text and 0x00FFFFFF or 0x33000000), shape(color, 10, line), shape(-1, 10))
            setOnClickListener { act() }
        }
        val buttons = LinearLayout(activity).apply {
            gravity = Gravity.END
            if (question.canRefuse) addView(button(R.string.cancel, look.text, 0, look.line) { dialog.dismiss() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) })
            addView(button(R.string.ok, look.onBrand, look.brand, 0, yes).apply {
                id = View.generateViewId()
                // An Enter that the system does not count goes on to what is below: not to Cancel.
                field?.nextFocusDownId = id
            })
        }
        val text = TextView(activity).apply {
            setText(question.text)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(look.text)
            setLineSpacing(0f, 1.2f)
        }
        val foot = LinearLayout(activity).apply {
            if (field != null) addView(field)
            addView(buttons)
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            // A long text scrolls, and leaves the field and the buttons where they are.
            addView(ScrollView(activity).apply { addView(text); defaultFocusHighlightEnabled = false }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, 1f))
            addView(foot, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        val arrange: () -> Unit = {
            // On a phone on its side the keyboard leaves room for one row: the field and the buttons beside each other.
            val metrics = activity.resources.displayMetrics
            val isLow = field != null && metrics.heightPixels < dp(LOW)
            foot.orientation = if (isLow) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            field?.layoutParams = LinearLayout.LayoutParams(if (isLow) 0 else MATCH_PARENT, WRAP_CONTENT, if (isLow) 1f else 0f).apply { if (isLow) marginEnd = dp(8) else topMargin = dp(16) }
            buttons.layoutParams = LinearLayout.LayoutParams(if (isLow) WRAP_CONTENT else MATCH_PARENT, WRAP_CONTENT).apply { if (!isLow) topMargin = dp(20) }
            text.setPadding(0, 0, 0, if (isLow) dp(12) else 0)
            column.setPadding(dp(20), dp(if (isLow) 12 else 20), dp(20), dp(if (isLow) 12 else 16))
            dialog.window?.setLayout(minOf(metrics.widthPixels, dp((if (isLow) LOW else WIDEST) + 2 * SIDE)), WRAP_CONTENT)
        }

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(column)
        dialog.setCanceledOnTouchOutside(true)
        val now = Open(question, reply, dialog, field, lookNow(), arrange)
        // Back, a touch beside it, or a button. Not where the app itself has taken it away.
        dialog.setOnDismissListener {
            if (open !== now) return@setOnDismissListener
            open = null
            reply.no()
        }
        dialog.window?.apply {
            // Heard by a screen reader, not seen.
            setTitle(activity.getString(R.string.app_name))
            setBackgroundDrawable(InsetDrawable(shape(look.card, 16, look.line), dp(SIDE)))
            if (field != null) @Suppress("DEPRECATION") setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        arrange()
        open = now
        field?.requestFocus()
        dialog.show()
    }

    /** In the page's language, which need not be the system's. The app has two. */
    @SuppressLint("AppBundleLocaleChanges") // The bundle is not split by language, app/build.gradle.kts; lint does not see it.
    private fun words() = when (val tag = language()) {
        null -> activity
        else -> activity.createConfigurationContext(Configuration(activity.resources.configuration).apply {
            setLocale(if (Locale.forLanguageTag(tag).language == "zh") Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH)
        })
    }.resources

    private companion object {
        /** In dp: how wide the card is at most, and how far from the window's sides. */
        const val WIDEST = 400
        const val SIDE = 24
        /** A window lower than this, in dp, has no room for a field, buttons and a keyboard. */
        const val LOW = 480
    }
}
