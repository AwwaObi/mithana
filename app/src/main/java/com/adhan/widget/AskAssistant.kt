package com.adhan.widget

import android.content.Intent
import android.text.InputType
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * «اطلب من مساعدك» (the button beside the settings cog): the user writes what they want, and it
 * goes through the share sheet to the assistant they pick (Claude, Gemini, ChatGPT…) with a
 * note telling it how to answer with a [Commands] link. No AI runs in the app itself.
 */
object AskAssistant {
    /** Read by the assistant, not the user: kept in English, which every assistant reads best. */
    internal fun prompt(request: String) = buildString {
        append(request.trim())
        append("\n\n---\n")
        append("This is a request for the Mithana prayer-times app. Use the \"mithana\" skill if you have it, ")
        append("else read https://awwaobi.github.io/mithana/assistant.html. Reply with one Mithana command link ")
        append("that does it and one short line saying what it does, in my language. Use only the keys listed there; ")
        append("if Mithana can't do it by link, say so.")
    }

    fun show(main: MainActivity) {
        val d = main.resources.displayMetrics.density
        val input = TextInputEditText(main).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 6
        }
        val field = TextInputLayout(main).apply {
            hint = t("مثال: المظهر داكن، وأذان الفجر بصوت المسجد النبوي")
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            addView(input)
        }
        val box = LinearLayout(main).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((24 * d).toInt(), (8 * d).toInt(), (24 * d).toInt(), 0)
            addView(field)
        }
        val dialog = MaterialAlertDialogBuilder(main)
            .setTitle(t("اطلب من مساعدك"))
            .setView(box)
            .setPositiveButton(t("أرسل للمساعد"), null)
            .setNegativeButton(t("إلغاء"), null)
            .show()
        // Kept open on an empty request (the button does nothing until something is written).
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = input.text?.toString().orEmpty()
            if (text.isBlank()) return@setOnClickListener
            dialog.dismiss()
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt(text))
            runCatching { main.startActivity(Intent.createChooser(send, t("اختر مساعدك"))) }
                .onFailure { main.toast(t("ما فيه تطبيق يستقبل الطلب")) }
        }
        input.requestFocus()
    }
}
