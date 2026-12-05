package am.samsoft.handtop.ui

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.annotation.StringRes
import am.samsoft.handtop.R

/**
 * A dialog builder in the current theme: Android's dark dialog for the modern look, a light
 * one (dark text, navy buttons) for the classic look, whose window [showDialog] then gives
 * a raised gray frame and raised buttons.
 */
fun Context.dialogBuilder(): AlertDialog.Builder {
    val style = Themes.current.dialogStyle
    return if (style == 0) AlertDialog.Builder(this) else AlertDialog.Builder(this, style)
}

/**
 * Shows the dialog from [builder], keeping HandTop full screen while it is open. A text field
 * in it does not bring the on-screen keyboard up by itself: touching the field does.
 */
fun showDialog(builder: AlertDialog.Builder): AlertDialog {
    val dialog = builder.create()
    // Above the keyboard when it is up, so a field near the bottom stays visible. Deprecated
    // since Android 11 in favour of keyboard insets, which fit a full-screen window; a dialog is
    // a floating window, and for those the flag still moves it and has no replacement.
    @Suppress("DEPRECATION")
    dialog.window?.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
    )
    dialog.setOnShowListener {
        dialog.window?.decorView?.hideSystemBarsOfWindow()
        if (Themes.current.bevelled) {
            val context = dialog.context
            dialog.window?.setBackgroundDrawable(context.bevel(Bevel.RAISED))
            for (which in listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL)) {
                dialog.getButton(which)?.styleButton()
            }
        }
    }
    dialog.show()
    return dialog
}

/**
 * Asks for a name: [title], a one-line field starting with [initial] (selected), and [confirm].
 * The keyboard stays a keyboard (no full-screen edit box) and its Done key confirms; [onName]
 * gets the trimmed name, never an empty one.
 */
fun Context.askName(@StringRes title: Int, initial: String, @StringRes confirm: Int, onName: (String) -> Unit) {
    val field = EditText(this).apply {
        setText(initial)
        setSingleLine()
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        styleField()
        selectAll()
    }
    val box = FrameLayout(this).apply {
        setPadding(dpi(20), dpi(8), dpi(20), 0)
        addView(field)
    }
    val dialog = showDialog(
        dialogBuilder()
            .setTitle(title)
            .setView(box)
            .setPositiveButton(confirm) { _, _ ->
                val name = field.text.toString().trim()
                if (name.isNotEmpty()) onName(name)
            }
            .setNegativeButton(android.R.string.cancel, null),
    )
    field.setOnEditorActionListener { _, action, _ ->
        if (action != EditorInfo.IME_ACTION_DONE) return@setOnEditorActionListener false
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.performClick()
        true
    }
}
