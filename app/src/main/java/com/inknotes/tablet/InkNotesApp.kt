package com.inknotes.tablet

import android.app.Application
import com.inknotes.tablet.security.AppSecurityManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class InkNotesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching {
            PDFBoxResourceLoader.init(applicationContext)
        }
        runCatching {
            AppSecurityManager.cleanupTemporaryCache(cacheDir)
        }
    }
}
