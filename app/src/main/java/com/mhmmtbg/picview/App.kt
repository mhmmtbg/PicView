package com.mhmmtbg.picview

import android.app.Application
import com.mhmmtbg.picview.data.Prefs
import com.mhmmtbg.picview.data.Store
import com.mhmmtbg.picview.ui.C
import java.io.File

class App : Application() {
    lateinit var prefs: Prefs; lateinit var store: Store
    override fun onCreate() {
        super.onCreate(); prefs = Prefs(this); store = Store(this); C.light = prefs.light
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e -> runCatching { File(filesDir, "crash.txt").writeText(BuildConfig.VERSION_NAME + "\n" + e.stackTraceToString()) }; old?.uncaughtException(t, e) }
    }
}
