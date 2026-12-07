package com.water.pure.ui.screen

import android.os.Bundle
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView

/** Apply camera preferences after ZXing has read the intent and before preview starts. */
class PortraitCaptureActivity : CaptureActivity() {
    private lateinit var scanner: DecoratedBarcodeView

    override fun initializeContent(): DecoratedBarcodeView = super.initializeContent().also { scanner = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        scanner.barcodeView.cameraSettings.apply {
            setBarcodeSceneModeEnabled(true)
            setExposureEnabled(true)
            setMeteringEnabled(true)
            setContinuousFocusEnabled(true)
        }
    }
}
