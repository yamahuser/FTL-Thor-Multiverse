package ftl.android.app.game

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.ContextThemeWrapper
import android.view.View
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import kotlin.math.roundToInt

internal enum class CursorStyle(val label: String) {
    CROSSHAIR("Crosshair"), BRACKETS("Brackets"), DOT("Dot"), ARROW("Arrow");

    fun draw(edge: Boolean, rect: (Int, Int, Int, Int) -> Unit) {
        fun stroke(left: Int, top: Int, right: Int, bottom: Int) {
            val padding = if (edge) 1 else 0
            rect(left - padding, top - padding, right + padding, bottom + padding)
        }
        when (this) {
            CROSSHAIR -> {
                stroke(-7, -1, 8, 2)
                stroke(-1, -7, 2, 8)
            }
            BRACKETS -> {
                for (left in listOf(-7, 4)) for (top in listOf(-7, 4)) {
                    stroke(left, top + if (top < 0) 0 else 2, left + 3, top + if (top < 0) 1 else 3)
                    stroke(left + if (left < 0) 0 else 2, top, left + if (left < 0) 1 else 3, top + 3)
                }
            }
            DOT -> {
                stroke(-2, -1, 3, 2)
                stroke(-1, -2, 2, 3)
            }
            ARROW -> {
                for (row in 0..7) stroke(0, row, row / 2 + 1, row + 1)
                stroke(1, 6, 3, 9)
                stroke(2, 8, 4, 10)
            }
        }
    }
}

internal enum class CursorTint(val label: String, val rgb: Int) {
    AMBER("Amber", 0xffffdc37.toInt()), WHITE("White", Color.WHITE), CYAN("Cyan", 0xff75efff.toInt());
}

class CursorSettings private constructor(
    internal val size: Int,
    internal val sensitivity: Int,
    internal val style: CursorStyle,
    internal val tint: CursorTint,
) {
    internal fun unit(height: Int) = (height / 400f).roundToInt().coerceAtLeast(2) * (size / 100f)
    internal val speed get() = sensitivity / 100f

    companion object {
        private fun storage(context: Context) = context.getSharedPreferences("thor-cursor", Context.MODE_PRIVATE)

        fun read(context: Context): CursorSettings {
            val values = storage(context)
            val style = CursorStyle.entries.firstOrNull { it.name == values.getString("style", null) }
            val tint = CursorTint.entries.firstOrNull { it.name == values.getString("tint", null) }
            return CursorSettings(
                values.getInt("size", 100).coerceIn(50, 200),
                values.getInt("sensitivity", 100).coerceIn(40, 200),
                style ?: CursorStyle.CROSSHAIR, tint ?: CursorTint.AMBER,
            )
        }

        internal fun of(size: Int, sensitivity: Int, style: CursorStyle, tint: CursorTint) =
            CursorSettings(size, sensitivity, style, tint)

        internal fun save(context: Context, settings: CursorSettings) {
            storage(context).edit().putInt("size", settings.size).putInt("sensitivity", settings.sensitivity)
                .putString("style", settings.style.name).putString("tint", settings.tint.name).apply()
        }
    }
}

internal fun Canvas.drawCursorGlyph(x: Float, y: Float, unit: Float, settings: CursorSettings, paint: Paint) {
    paint.style = Paint.Style.FILL
    for (edge in listOf(true, false)) {
        paint.color = if (edge) 0xff0a1015.toInt() else settings.tint.rgb
        settings.style.draw(edge) { left, top, right, bottom ->
            drawRect(x + left * unit, y + top * unit, x + right * unit, y + bottom * unit, paint)
        }
    }
    if (settings.style == CursorStyle.CROSSHAIR) {
        paint.color = Color.WHITE
        drawRect(x - unit, y - unit, x + 2 * unit, y + 2 * unit, paint)
    }
}

fun showCursorSettings(owner: Activity, onApplied: (CursorSettings) -> Unit, onClosed: () -> Unit) {
    val initial = CursorSettings.read(owner)
    val context = ContextThemeWrapper(owner, android.R.style.Theme_Material)
    fun dp(value: Int) = (owner.resources.displayMetrics.density * value).roundToInt()
    var size = initial.size
    var sensitivity = initial.sensitivity
    val style = Spinner(context)
    val tint = Spinner(context)
    val preview = object : View(context) {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(0xff0e1a21.toInt())
            val choices = CursorSettings.of(size, sensitivity, CursorStyle.entries[style.selectedItemPosition.coerceAtLeast(0)],
                CursorTint.entries[tint.selectedItemPosition.coerceAtLeast(0)])
            canvas.drawCursorGlyph(width / 2f, height / 2f, choices.unit(owner.resources.displayMetrics.heightPixels), choices, ink)
        }
    }.apply { contentDescription = "Cursor preview" }
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(24), dp(4), dp(24), dp(8))
        addView(preview, LinearLayout.LayoutParams(-1, dp(58)))
    }
    fun addSlider(label: String, minimum: Int, value: Int, change: (Int) -> Unit): SeekBar {
        val title = TextView(context).apply { textSize = 16f; text = "$label  $value%" }
        val bar = SeekBar(context).apply {
            min = minimum
            max = 200
            progress = value
            contentDescription = label
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(view: SeekBar, progress: Int, fromUser: Boolean) {
                    title.text = "$label  $progress%"
                    change(progress)
                    preview.invalidate()
                }
                override fun onStartTrackingTouch(view: SeekBar) = Unit
                override fun onStopTrackingTouch(view: SeekBar) = Unit
            })
        }
        body.addView(title)
        body.addView(bar, LinearLayout.LayoutParams(-1, dp(42)))
        return bar
    }
    val sizeBar = addSlider("Cursor size", 50, size) { size = it }
    val speedBar = addSlider("Stick sensitivity", 40, sensitivity) { sensitivity = it }
    val options = LinearLayout(context)
    fun addOptions(label: String, control: Spinner, labels: List<String>, selection: Int) {
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        column.addView(TextView(context).apply { text = label; textSize = 16f })
        control.contentDescription = label
        control.adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, labels)
        control.setSelection(selection)
        control.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) = Unit
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                preview.invalidate()
            }
        }
        column.addView(control, LinearLayout.LayoutParams(-1, dp(48)))
        options.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
    }
    addOptions("Style", style, CursorStyle.entries.map { it.label }, initial.style.ordinal)
    addOptions("Color", tint, CursorTint.entries.map { it.label }, initial.tint.ordinal)
    body.addView(options)

    val dialog = AlertDialog.Builder(owner).setTitle("Controller cursor")
        .setView(android.widget.ScrollView(context).apply { addView(body) })
        .setNegativeButton("Cancel", null).setNeutralButton("Reset", null)
        .setPositiveButton("Save") { _, _ ->
            val settings = CursorSettings.of(size, sensitivity, CursorStyle.entries[style.selectedItemPosition],
                CursorTint.entries[tint.selectedItemPosition])
            CursorSettings.save(owner, settings)
            onApplied(settings)
        }.create()
    dialog.setOnShowListener {
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            sizeBar.progress = 100
            speedBar.progress = 100
            style.setSelection(CursorStyle.CROSSHAIR.ordinal)
            tint.setSelection(CursorTint.AMBER.ordinal)
            preview.invalidate()
        }
    }
    dialog.setOnDismissListener { onClosed() }
    dialog.show()
}
