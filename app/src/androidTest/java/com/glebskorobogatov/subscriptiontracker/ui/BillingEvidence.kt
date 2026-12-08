package com.glebskorobogatov.subscriptiontracker.ui

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File

internal fun captureBillingEvidence(scene: String) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let(::File)
        ?: File(instrumentation.targetContext.cacheDir, "r4-billing-evidence")
    val file = File(directory, "r4-$scene.png")
    file.parentFile?.mkdirs()
    val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
    try {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    } finally {
        bitmap.recycle()
    }
    check(file.length() > 0)
}
