package io.github.jkager.wghome

import android.Manifest.permission
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.*

fun Context.setup(): Setup {
    val installed = packageManager.getLaunchIntentForPackage(WG) != null
    val current = Setup(installed, installed && granted(CONTROL), granted(permission.ACCESS_FINE_LOCATION),
        locationOn(), installed && unrestricted(), settings().tunnel,
        installed && prefs.getBoolean("remote", false), prefs.getString("approved", "").orEmpty())
    if (current.remaining > 0) resetSetupAcknowledgment()
    return current
}

internal fun Activity.applyInsets() {
    requireViewById<View>(android.R.id.content).setOnApplyWindowInsetsListener { view, insets ->
        val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        insets
    }
}

abstract class Screen : Activity() {
    protected val body by lazy { requireViewById<LinearLayout>(R.id.body) }
    protected val Int.dp get() = (this * resources.displayMetrics.density).toInt()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.main)
        applyInsets()
        val checklist = this is SetupActivity
        requireViewById<View>(R.id.back).apply {
            visibility = if (checklist) View.VISIBLE else View.GONE
            setOnClickListener { finish() }
        }
        if (checklist) {
            requireViewById<TextView>(R.id.title).setText(R.string.setup)
            requireViewById<View>(R.id.history).visibility = View.GONE
            requireViewById<View>(R.id.checklist).visibility = View.GONE
        }
    }

    override fun onResume() {
        super.onResume()
        resumeMonitoring()
    }

    protected fun LinearLayout.label(value: String, size: Int = 14, color: Int = R.color.secondary,
                                     bold: Boolean = false) = TextView(context).also {
        it.text = value
        it.textSize = size.toFloat()
        it.setTextColor(getColor(color))
        if (bold) it.typeface = android.graphics.Typeface.DEFAULT_BOLD
        addView(it)
    }

    protected fun heading(value: String) {
        body.label(value, 14, R.color.accent, true).setPadding(12.dp, 20.dp, 0, 8.dp)
    }

    protected fun LinearLayout.surface(color: Int) {
        background = GradientDrawable().apply {
            setColor(context.getColor(color))
            cornerRadius = 19.dp.toFloat()
        }
        clipToOutline = true
    }

    protected fun card(color: Int = R.color.surface) = LinearLayout(this).also {
        it.orientation = LinearLayout.VERTICAL
        it.surface(color)
        body.addView(it)
    }

    protected fun LinearLayout.row(title: String, detail: String = "", icon: Int = 0,
                                   tint: Int = R.color.accent, action: (() -> Unit)? = null): LinearLayout {
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(15.dp, 12.dp, 15.dp, 12.dp)
        row.minimumHeight = 54.dp
        if (childCount > 0) addView(View(context).apply { setBackgroundColor(getColor(R.color.background)) }, -1, 1.dp)
        if (icon != 0) row.addView(ImageView(context).apply {
            setImageResource(icon)
            setColorFilter(getColor(tint))
            setPadding(0, 0, 12.dp, 0)
        })
        val text = LinearLayout(context)
        text.orientation = LinearLayout.VERTICAL
        text.label(title, 16, R.color.primary)
        if (detail.isNotEmpty()) text.label(detail).setPadding(0, 3.dp, 0, 0)
        row.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
        if (action != null) {
            row.setOnClickListener { action() }
            row.foreground = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x22008070), null, null)
            row.addView(ImageView(context).apply { setImageResource(R.drawable.chevron) })
        }
        addView(row)
        return row
    }

    protected fun editName(tunnel: Boolean, initial: String, saved: (String) -> Unit) {
        val field = EditText(this).apply {
            setHint(if (tunnel) R.string.hint else R.string.ssid)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            isSingleLine = true
            setText(initial)
            selectAll()
        }
        val builder = AlertDialog.Builder(this).setTitle(if (tunnel) R.string.tunnel else R.string.add_name)
        if (tunnel) builder.setMessage(if (settings().enabled)
            "Changing the name pauses automation. Match the name in WireGuard exactly."
            else "Match the name in WireGuard exactly. Only the format can be checked.")
        val dialog = builder.setView(FrameLayout(this).apply {
            setPadding(20.dp, 0, 20.dp, 0)
            addView(field)
        }).setPositiveButton(R.string.save, null).setNegativeButton(android.R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = field.text.toString()
            when {
                tunnel && !tunnelName.matches(name) -> field.error = getString(R.string.invalid_name)
                !tunnel && name.toByteArray().size !in 1..32 -> field.error = getString(R.string.invalid_ssid)
                else -> { dialog.dismiss(); saved(name) }
            }
        }
    }

    protected fun editTunnel(refresh: () -> Unit) {
        editName(true, settings().tunnel) { name ->
            if (name != settings().tunnel) {
                if (settings().enabled) disable()
                prefs.edit().remove("approved").apply()
                portable.edit().putString("tunnel", name).apply()
                refresh()
            }
        }
    }

    protected fun disable() {
        record("Automation disabled · ${settings().tunnel}")
        prefs.edit().putBoolean("enabled", false).remove(STATUS).apply()
        stopService(Intent(this, Monitor::class.java))
    }
}
