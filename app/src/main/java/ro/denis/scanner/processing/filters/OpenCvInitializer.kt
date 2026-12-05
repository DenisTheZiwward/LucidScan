package ro.denis.scanner.processing.filters

import org.opencv.android.OpenCVLoader
import javax.inject.Inject
import javax.inject.Singleton

/** Thread-safe one-time initializer for the bundled OpenCV native library. */
@Singleton
class OpenCvInitializer @Inject constructor() {

    @Volatile
    private var initialized = false

    fun ensureInitialized(): Boolean {
        if (initialized) return true
        return synchronized(this) {
            if (initialized) {
                true
            } else {
                OpenCVLoader.initLocal().also { loaded ->
                    initialized = loaded
                }
            }
        }
    }
}
