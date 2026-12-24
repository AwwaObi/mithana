package com.adhan.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Receives a [Commands] link (`https://awwaobi.github.io/mithana/do#…`) tapped in an assistant's
 * reply or a browser, and hands its command to the app's own screen, in the app's own task.
 * Nothing is drawn here.
 */
class CommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from the recent apps, Android repeats the first link: its command was already dealt with.
        val again = (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        val command = if (again) null else Commands.fragmentOf(intent?.data)
        val open = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // A link to the page with no command opens the app as it is.
        if (!command.isNullOrBlank()) open.putExtra(MainActivity.EXTRA_COMMAND, command)
        startActivity(open)
        finish()
    }
}
