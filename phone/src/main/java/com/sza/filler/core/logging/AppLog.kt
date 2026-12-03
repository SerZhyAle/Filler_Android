package com.sza.filler.core.logging

import android.util.Log

/**
 * Lightweight zero-dependency logging facade forwarding to [LoggingHelper].
 *
 * Replaces Timber in Filler so `phone` requires no third-party logging library while routing
 * all application logs through the single asynchronous session/crash file logger.
 */
object AppLog {

    fun v(tag: String, message: String, throwable: Throwable? = null) {
        LoggingHelper.log(Log.VERBOSE, tag, message, throwable)
    }

    fun d(tag: String, message: String, throwable: Throwable? = null) {
        LoggingHelper.log(Log.DEBUG, tag, message, throwable)
    }

    fun i(tag: String, message: String, throwable: Throwable? = null) {
        LoggingHelper.log(Log.INFO, tag, message, throwable)
    }

    fun w(tag: String, message: String, throwable: Throwable? = null) {
        LoggingHelper.log(Log.WARN, tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable? = null) {
        LoggingHelper.log(Log.ERROR, tag, message, throwable)
    }
}
