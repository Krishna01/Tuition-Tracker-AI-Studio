package com.example

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.initialize

object AppCheckInit {
    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            try {
                Firebase.initialize(context.applicationContext)
                Firebase.appCheck.installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                installed = true
            } catch (e: Exception) {
                Log.w("AppCheckInit", "Debug App Check initialization skipped", e)
            }
        }
    }
}
