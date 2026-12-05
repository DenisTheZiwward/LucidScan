package ro.denis.scanner

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp

/** Application entry point configured with Hilt dependency injection and PdfBox resources. */
@HiltAndroidApp
class ScannerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
    }
}
