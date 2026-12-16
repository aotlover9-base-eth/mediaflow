package com.mediaflow.app.core.logging

import android.util.Log

/**
 * On-device Logcat logger. Never logs credentials or sends logs off the device.
 */
object LocalLog {
    private const val PREFIX = "MediaFlow"

    fun d(tag: String, message: String) {
        Log.d("$PREFIX/$tag", message)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w("$PREFIX/$tag", message, throwable)
        } else {
            Log.w("$PREFIX/$tag", message)
        }
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$PREFIX/$tag", message, throwable)
        } else {
            Log.e("$PREFIX/$tag", message)
        }
    }
}
