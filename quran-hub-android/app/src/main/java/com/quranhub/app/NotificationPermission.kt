package com.quranhub.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Android 13+ hides an app's notifications until the user allows them. Download progress (and the
 * foreground-service notification Play requires for long downloads) needs them, so the first time a
 * download starts we ask once per app run. Recitation playback does not need it: media notifications are exempt.
 */
object NotificationPermission {
    private var launcher: ActivityResultLauncher<String>? = null
    private var askedThisRun = false

    /** Call from [ComponentActivity.onCreate], before the activity is started. */
    fun register(activity: ComponentActivity) {
        launcher = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    }

    fun isGranted(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Asks for the permission if it is missing; at most once per app run, so a refusal is respected. */
    fun requestIfNeeded(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || askedThisRun || isGranted(context)) return
        val l = launcher ?: return
        askedThisRun = true
        runCatching { l.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}
