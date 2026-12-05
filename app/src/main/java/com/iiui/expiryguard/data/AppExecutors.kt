package com.iiui.expiryguard.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Simple background executor and main-thread Handler for running SQLite work off the UI thread.
 * A single-threaded disk executor keeps SQLite operations strictly ordered without heavy libraries.
 */
object AppExecutors {
    val diskIO: ExecutorService = Executors.newSingleThreadExecutor()
    val mainThread: Handler = Handler(Looper.getMainLooper())

    fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainThread.post(block)
        }
    }
}
