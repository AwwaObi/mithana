package com.adhan.widget

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import com.google.android.material.textfield.TextInputLayout

/**
 * The context to make a TextInputEditText with when it goes into an outlined [TextInputLayout]: the
 * box draws the frame, and a field made with the plain context adds its own underline over it.
 */
fun Context.outlinedField(): Context =
    ContextThemeWrapper(this, com.google.android.material.R.style.ThemeOverlay_Material3_TextInputEditText_OutlinedBox)

/** [field] in the app's outlined box, its hint kept. */
fun outlinedBox(ctx: Context, field: View): TextInputLayout =
    TextInputLayout(ctx, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply { addView(field) }
