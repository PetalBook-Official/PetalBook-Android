package app.petalbook.android

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView

/** One sentence of the app's own in the middle of the window, and one answer. [waits]: something is under way. [act]: the answer was pressed; [over]: it is gone, pressed or not. */
class Card(activity: Activity, look: Look, words: Int, waits: Boolean, action: Int, act: () -> Unit = {}, over: () -> Unit) : Dialog(activity, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar) {
    init {
        val dp = activity::dp
        val said = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (waits) addView(ProgressBar(activity).apply { indeterminateTintList = ColorStateList.valueOf(look.accent) }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(12) })
            addView(TextView(activity).apply { text = activity.words.getText(words); setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f); setTextColor(look.text) }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(12))
            addView(said)
            addView(quietButton(activity, look, action, null) { act(); dismiss() }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { gravity = Gravity.END; topMargin = dp(16) })
        }
        setContentView(ScrollView(activity).apply {
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(look.sheet); setStroke(maxOf(1, dp(1) / 2), look.line) }
            addView(column)
        })
        setOnDismissListener { over() }
        window?.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setLayout(minOf(activity.window.decorView.width - dp(32), dp(320)), WRAP_CONTENT)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(DIM)
        }
    }

    companion object {
        /** Under a sheet or a card, as in Core. */
        const val DIM = 0.3f
    }
}

fun Context.dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

/** 40 dp to the eye and 48 to the finger. [of]: what it is for, for those who only hear it. */
fun quietButton(context: Context, look: Look, words: Int, of: String?, act: () -> Unit) = Button(context).apply {
    val dp = context::dp
    text = context.words.getText(words)
    if (of != null) contentDescription = "${context.words.getString(words)}, $of"
    isAllCaps = false
    stateListAnimator = null
    typeface = Typeface.create(Typeface.DEFAULT, 500, false)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    setTextColor(look.text)
    minWidth = dp(64); minimumWidth = dp(64); minHeight = dp(48); minimumHeight = dp(48)
    val shape = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(look.quiet) }
    background = InsetDrawable(RippleDrawable(ColorStateList.valueOf(look.pressed()), shape, null), 0, dp(4), 0, dp(4))
    setPadding(dp(14), dp(8), dp(14), dp(8))
    setOnClickListener { act() }
}
