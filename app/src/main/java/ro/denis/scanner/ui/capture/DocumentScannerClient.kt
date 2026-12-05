package ro.denis.scanner.ui.capture

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/** Result of requesting a launchable ML Kit Document Scanner [IntentSender]. */
sealed interface ScannerLaunchResult {
    data class Ready(val intentSender: IntentSender) : ScannerLaunchResult
    data object PlayServicesUnavailable : ScannerLaunchResult
    data object ScannerModuleUnavailable : ScannerLaunchResult
}

/**
 * Configures and invokes Google ML Kit Document Scanner with the fixed project options:
 * `SCANNER_MODE_BASE`, gallery import allowed, up to 50 pages, and JPEG result format.
 */
object DocumentScannerClient {
    const val PAGE_LIMIT = 50

    private fun buildOptions(pageLimit: Int): GmsDocumentScannerOptions =
        GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_BASE)
            .setGalleryImportAllowed(true)
            .setPageLimit(pageLimit.coerceIn(1, PAGE_LIMIT))
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .build()

    fun requestScanIntent(
        activity: Activity,
        pageLimit: Int = PAGE_LIMIT,
        onResult: (ScannerLaunchResult) -> Unit,
    ) {
        val playServicesStatus = GoogleApiAvailability
            .getInstance()
            .isGooglePlayServicesAvailable(activity)
        if (playServicesStatus != ConnectionResult.SUCCESS) {
            onResult(ScannerLaunchResult.PlayServicesUnavailable)
            return
        }

        GmsDocumentScanning.getClient(buildOptions(pageLimit))
            .getStartScanIntent(activity)
            .addOnSuccessListener { intentSender ->
                onResult(ScannerLaunchResult.Ready(intentSender))
            }
            .addOnFailureListener {
                onResult(ScannerLaunchResult.ScannerModuleUnavailable)
            }
    }

    fun extractPageUris(data: Intent?): List<Uri> =
        GmsDocumentScanningResult.fromActivityResultIntent(data)
            ?.pages
            ?.map { it.imageUri }
            .orEmpty()
}

/** Unwraps [ContextWrapper] layers to locate the host [Activity]. */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
