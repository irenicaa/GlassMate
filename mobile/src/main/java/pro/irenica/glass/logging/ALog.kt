package pro.irenica.glass.logging

import android.util.Log

class ALog {
    fun v(tag: String, message: String, error: Throwable? = null) = write(Log.VERBOSE, tag, message, error)
    fun d(tag: String, message: String, error: Throwable? = null) = write(Log.DEBUG, tag, message, error)
    fun i(tag: String, message: String, error: Throwable? = null) = write(Log.INFO, tag, message, error)
    fun w(tag: String, message: String, error: Throwable? = null) = write(Log.WARN, tag, message, error)
    fun e(tag: String, message: String, error: Throwable? = null) = write(Log.ERROR, tag, message, error)

    private fun write(priority: Int, tag: String, message: String, error: Throwable?): Int =
        if (error == null) Log.println(priority, tag, message)
        else Log.println(priority, tag, "$message\n${Log.getStackTraceString(error)}")
}
