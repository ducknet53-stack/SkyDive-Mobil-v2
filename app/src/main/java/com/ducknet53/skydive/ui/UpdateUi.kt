package com.ducknet53.skydive.ui

import android.app.Activity
import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.ducknet53.skydive.R
import com.ducknet53.skydive.update.Updater
import com.google.android.material.button.MaterialButton

/** Update dialog + the "Updates" row at the bottom of Settings. */
object UpdateUi {

    /** Silent check on app start: only speaks up when a newer version exists. */
    fun checkOnStart(activity: Activity) {
        Updater.check(activity, onAvailable = { release ->
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) showDialog(activity, release)
            }
        })
    }

    fun showDialog(activity: Activity, release: Updater.Release) {
        val notes = release.notes.trim().take(600)
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_available_title, release.version))
            .setMessage(
                if (notes.isBlank()) activity.getString(R.string.update_available_message, Updater.CURRENT)
                else notes
            )
            .setPositiveButton(R.string.update_download_install) { _, _ ->
                Updater.downloadAndInstall(activity, release) { msg ->
                    activity.runOnUiThread {
                        Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton(R.string.update_later, null)
            .show()
    }

    /** Appends the updates section (current version + check button) to the settings scroll content. */
    fun attachSection(context: Context, parent: ViewGroup) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val section = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }
        section.addView(TextView(context).apply {
            setText(R.string.update_section_title)
            textSize = 18f
        })
        val status = TextView(context).apply {
            text = context.getString(R.string.update_current_version, Updater.CURRENT)
            textSize = 14f
            setPadding(0, dp(6), 0, dp(12))
        }
        section.addView(status)
        val button = MaterialButton(context).apply {
            setText(R.string.update_check_button)
        }
        button.setOnClickListener {
            button.isEnabled = false
            status.setText(R.string.update_checking)
            Updater.check(
                context,
                onAvailable = { release ->
                    (context as? Activity)?.runOnUiThread {
                        button.isEnabled = true
                        status.text = context.getString(R.string.update_available_title, release.version)
                        showDialog(context, release)
                    }
                },
                onUpToDate = {
                    (context as? Activity)?.runOnUiThread {
                        button.isEnabled = true
                        status.text = context.getString(R.string.update_up_to_date, Updater.CURRENT)
                    }
                },
                onError = { msg ->
                    (context as? Activity)?.runOnUiThread {
                        button.isEnabled = true
                        status.text = context.getString(R.string.update_check_failed, msg)
                    }
                },
            )
        }
        section.addView(button)
        parent.addView(section)
    }
}
