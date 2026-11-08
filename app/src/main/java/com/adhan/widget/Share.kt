package com.adhan.widget

import android.content.Context
import android.content.Intent

/** Sends a text to another app (WhatsApp, messages…), signed with the app's name. */
object Share {
    fun text(ctx: Context, text: String) {
        val body = text + "\n\n— " + t("من تطبيق مئذنة")
        runCatching {
            ctx.startActivity(
                Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body), t("مشاركة"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
