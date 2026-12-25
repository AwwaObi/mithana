package com.adhan.widget

import android.content.Intent
import android.text.InputType
import android.widget.LinearLayout
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * The button beside the settings cog opens the app's own assistant ([AssistantFragment]). From there,
 * «اطلب من مساعدك» is for what it doesn't know: the user writes what they want, and it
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
        if (main.supportFragmentManager.findFragmentById(R.id.content) !is AssistantFragment) main.push(AssistantFragment())
    }

    /** [text]: what was already written in the app's assistant. */
    fun send(main: MainActivity, text: String) {
        val d = main.resources.displayMetrics.density
        val input = TextInputEditText(main.outlinedField()).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            maxLines = 6
            setText(text)
            setSelection(length())
        }
        val field = TextInputLayout(main, null, com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = t("مثال: المظهر داكن، وأذان الفجر بصوت المسجد النبوي")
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
            val request = input.text?.toString().orEmpty()
            if (request.isBlank()) return@setOnClickListener
            // Only for the app's settings: a question of religion isn't sent to an AI from here.
            if (HelpSearch.index(main).religious(request)) {
                field.error = t("هذا سؤال شرعي لا يجيب عنه المساعد. اسأل عنه أهل العلم.")
                return@setOnClickListener
            }
            dialog.dismiss()
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt(request))
            runCatching { main.startActivity(Intent.createChooser(send, t("اختر مساعدك"))) }
                .onFailure { main.toast(t("ما فيه تطبيق يستقبل الطلب")) }
        }
        input.requestFocus()
    }
}
