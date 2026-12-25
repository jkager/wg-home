package io.github.jkager.wghome

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.os.PersistableBundle
import android.os.Bundle
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LogActivity : Activity() {
    private var offset = 0
    private val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContentView(R.layout.history)
        applyInsets()
        requireViewById<View>(R.id.back).setOnClickListener { finish() }
        requireViewById<View>(R.id.log_settings).setOnClickListener { logSettings() }
        requireViewById<View>(R.id.more).setOnClickListener { anchor ->
            PopupMenu(this, anchor).apply {
                menu.add(R.string.export_log).setOnMenuItemClickListener { exportDialog(); true }
                menu.add(R.string.clear_log).setOnMenuItemClickListener { clearDialog(); true }
                show()
            }
        }
        requireViewById<Button>(R.id.older).setOnClickListener { offset += PAGE; refresh() }
        requireViewById<Button>(R.id.newer).setOnClickListener { offset -= PAGE; refresh() }
    }

    override fun onStart() {
        super.onStart()
        LogBook.changed = ::refresh
        refresh()
    }

    override fun onStop() {
        LogBook.changed = null
        super.onStop()
    }

    private fun refresh() {
        val page = offset
        LogBook.read(this, page, PAGE + 1) { entries ->
            if (isDestroyed || page != offset) return@read
            if (entries.isNullOrEmpty() && offset > 0) {
                offset = 0
                refresh()
                return@read
            }
            val rows = entries.orEmpty().take(PAGE).map {
                mapOf("when" to date.format(Date(it.time)), "event" to it.message)
            }
            requireViewById<TextView>(R.id.empty).apply {
                setText(if (entries == null) R.string.log_error else R.string.log_empty)
                visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            }
            requireViewById<ListView>(R.id.events).adapter = SimpleAdapter(this, rows,
                R.layout.entry, arrayOf("when", "event"), intArrayOf(R.id.timestamp, R.id.message))
            val more = entries != null && entries.size > PAGE
            requireViewById<View>(R.id.pages).visibility = if (more || page > 0) View.VISIBLE else View.GONE
            requireViewById<View>(R.id.newer).isEnabled = page > 0
            requireViewById<View>(R.id.older).isEnabled = more
        }
    }

    private fun clearDialog() {
        AlertDialog.Builder(this).setMessage(R.string.clear_question)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.clear) { _, _ ->
                offset = 0
                LogBook.update(this, clear = true) { cleanupFailed(R.string.clear_error) }
            }.show()
    }

    private fun cleanupFailed(message: Int) {
        if (isFinishing || isDestroyed) {
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this).setMessage(message).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun exportDialog() {
        AlertDialog.Builder(this).setMessage(R.string.export_hint)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.copy_text) { _, _ -> copyDiagnostics() }
            .setPositiveButton(R.string.save_file) { _, _ ->
                val save = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TITLE, "wg-home-diagnostics.txt")
                }
                startActivityForResult(save, EXPORT)
            }.show()
    }

    private fun logSettings() {
        val form = layoutInflater.inflate(R.layout.log_settings, null)
        val dialog = AlertDialog.Builder(this).setTitle(R.string.log_settings)
            .setView(form).setPositiveButton(android.R.string.ok, null).show()
        form.requireViewById<CheckBox>(R.id.record).apply {
            isChecked = recording
            setOnCheckedChangeListener { _, checked ->
                portable.edit().putBoolean(RECORD, checked).apply()
            }
        }
        val minutes = retention / 60000
        form.requireViewById<Button>(R.id.keep).text = if (minutes == 0L) getString(R.string.forever)
            else getString(R.string.keep, minutes / 1440, minutes / 60 % 24, minutes % 60)
        form.requireViewById<Button>(R.id.keep).setOnClickListener {
            dialog.dismiss()
            editRetention()
        }
    }

    private fun editRetention() {
        val form = layoutInflater.inflate(R.layout.duration, null)
        val total = retention / 60000
        fun field(id: Int, number: Long) = form.requireViewById<EditText>(id).apply {
            setText(String.format(Locale.ROOT, "%d", number))
            setSelectAllOnFocus(true)
        }
        val days = field(R.id.days, total / 1440)
        val hours = field(R.id.hours, total / 60 % 24)
        val minutes = field(R.id.minutes, total % 60)
        val unlimited = form.requireViewById<CheckBox>(R.id.unlimited)
        unlimited.setOnCheckedChangeListener { _, checked ->
            listOf(days, hours, minutes).forEach { it.isEnabled = !checked }
        }
        unlimited.isChecked = total == 0L
        val dialog = AlertDialog.Builder(this).setTitle(R.string.retention)
            .setMessage(R.string.retention_hint).setView(form)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.save, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = if (unlimited.isChecked) 0L else duration(days.text.toString().toLongOrNull() ?: -1,
                hours.text.toString().toIntOrNull() ?: -1, minutes.text.toString().toIntOrNull() ?: -1)
            if (value == null || value == 0L && !unlimited.isChecked) {
                Toast.makeText(this, R.string.invalid_duration, Toast.LENGTH_LONG).show()
            } else {
                portable.edit().putLong(RETENTION, value).apply()
                offset = 0
                LogBook.update(this) {
                    if (value > 0) cleanupFailed(R.string.retention_error)
                }
                dialog.dismiss()
            }
        }
    }

    private fun copyDiagnostics() {
        LogBook.read(this, 0, 100) { rows ->
            if (rows == null || isDestroyed) {
                Toast.makeText(this, R.string.log_error, Toast.LENGTH_LONG).show()
                return@read
            }
            val clip = ClipData.newPlainText(getString(R.string.app_name), diagnostics(rows))
            clip.description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
            getSystemService(ClipboardManager::class.java)!!.setPrimaryClip(clip)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != EXPORT || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        LogBook.read(this, 0, 100) { rows ->
            Thread {
                val saved = runCatching {
                    val text = diagnostics(requireNotNull(rows))
                    requireNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(text) }
                }.isSuccess
                runOnUiThread {
                    Toast.makeText(this, if (saved) R.string.exported else R.string.export_error,
                        Toast.LENGTH_LONG).show()
                }
            }.start()
        }
    }

    private companion object {
        const val PAGE = 50
        const val EXPORT = 1
    }
}
