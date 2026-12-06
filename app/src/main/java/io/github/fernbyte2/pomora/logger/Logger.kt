package io.github.fernbyte2.pomora.logger

import android.util.Log

object Logger {

    private const val GLOBAL_TAG = "Pomora"

    @JvmStatic
    fun d(tag: String, msg: String) = log("DEBUG", tag, msg)

    @JvmStatic
    fun i(tag: String, msg: String) = log("INFO", tag, msg)

    @JvmStatic
    fun w(tag: String, msg: String) = log("WARN", tag, msg)

    @JvmStatic
    fun e(tag: String, msg: String, throwable: Throwable? = null) {
        log("ERROR", tag, msg, throwable)
    }

    private fun log(level: String, tag: String, msg: String, throwable: Throwable? = null) {
        val fullTag = "$GLOBAL_TAG:$tag"
        when (level) {
            "DEBUG" -> Log.d(fullTag, msg, throwable)
            "INFO" -> Log.i(fullTag, msg, throwable)
            "WARN" -> Log.w(fullTag, msg, throwable)
            "ERROR" -> Log.e(fullTag, msg, throwable)
        }
        FileLogger.write(level, tag, msg, throwable)
    }
}
