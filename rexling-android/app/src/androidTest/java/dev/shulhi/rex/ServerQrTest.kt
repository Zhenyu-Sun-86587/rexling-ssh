package dev.shulhi.rex

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.app.ActivityOptionsCompat
import androidx.test.platform.app.InstrumentationRegistry
import com.google.zxing.client.android.Intents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class ServerQrTest {
    @get:Rule val ui=createComposeRule()

    @Test fun scanningAnAddressConnectsWithoutPressingConnect() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY))
        val scanner=object : ActivityResultRegistry() {
            var payload="rex://pair?token=example"
            override fun <I,O> onLaunch(requestCode: Int,contract: ActivityResultContract<I,O>,input: I,options: ActivityOptionsCompat?) {
                dispatchResult(requestCode,Activity.RESULT_OK,Intent().putExtra(Intents.Scan.RESULT,payload))
            }
        }
        val owner=object : ActivityResultRegistryOwner {
            override val activityResultRegistry=scanner
        }
        var saved: Pair<String,String>?=null
        ui.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                MaterialTheme {ServerEditor(null,onClose={},scanOnOpen=true) {name,url,_->
                    saved=name to url
                    null
                }}
            }
        }
        ui.onNodeWithText("Use the address QR code from Rex’s Tailscale settings.").assertExists()
        ui.onNodeWithText("Connect").assertIsNotEnabled()
        ui.runOnIdle {
            assertEquals(null,saved)
            scanner.payload="https://studio.tail1234.ts.net/"
        }
        val scan=ui.onNodeWithText("Pair via QR Code")
        val divider=ui.onNodeWithText("or")
        val form=ui.onNodeWithText("Host address")
        val connect=ui.onNodeWithText("Connect")
        val scanBounds=scan.fetchSemanticsNode().boundsInRoot
        assertEquals(form.fetchSemanticsNode().boundsInRoot.center.x,scanBounds.center.x,1f)
        assertTrue(scanBounds.bottom<=divider.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(divider.fetchSemanticsNode().boundsInRoot.bottom<=form.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(form.fetchSemanticsNode().boundsInRoot.bottom<=connect.fetchSemanticsNode().boundsInRoot.top)
        scan.performClick()
        ui.waitUntil(5_000) {ui.runOnUiThread {saved==("studio" to "https://studio.tail1234.ts.net")}}
    }
}
