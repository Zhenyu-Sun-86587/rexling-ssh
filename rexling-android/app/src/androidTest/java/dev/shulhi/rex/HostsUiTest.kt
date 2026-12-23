package dev.shulhi.rex

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.net.SocketTimeoutException

@RunWith(AndroidJUnit4::class)
class HostsUiTest {
    @get:Rule val ui=createComposeRule()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app=instrumentation.targetContext.applicationContext as Application
    private val denyPermission: LocalNetworkRequest={_,denied->denied()}

    private fun capture(name: String) {
        ui.waitForIdle();instrumentation.waitForIdleSync();Thread.sleep(350)
        File(app.cacheDir,"hosts-$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG,100,it)
        }
    }

    @Test fun hostsAreGroupedAndSearchable() {
        val jump=ServerProfile.create("Tokyo gateway","ssh://ubuntu@gateway.example","jump",ServerIcon.CLOUD).copy(needsSshSetup=true)
        val target=ServerProfile.create("Development","ssh://dev@127.0.0.1:1","target",ServerIcon.SERVER)
        val name="hosts-search-ui-${System.nanoTime()}"
        val prefs=app.getSharedPreferences(name,0)
        val store=ViewModelStore()
        lateinit var model: RexModel
        var dark by mutableStateOf(true)
        var opened=0
        prefs.edit().putString("servers",SavedServers.encode(listOf(target,jump))).commit()
        ui.runOnUiThread {model=RexModel(app,name);store.put("hosts",model)}
        try {
            ui.setContent {RexTheme(dark,ThemeCatalog.defaults[if(dark) 0 else 1]) {
                Surface(Modifier.fillMaxSize()) {
                    HostsPanel(model,denyPermission,onSettings={},onOpen={opened++})
                }
            }}
            ui.onNodeWithText("Rex hosts").assertIsDisplayed()
            ui.onNodeWithText("Old SSH hosts · setup required").assertIsDisplayed()
            ui.onNodeWithContentDescription("Connect Tokyo gateway").assertDoesNotExist()
            ui.onNodeWithText("Tokyo gateway").performClick()
            ui.onNodeWithText("Edit remote host").assertIsDisplayed()
            ui.onNodeWithContentDescription("Back to remote hosts").performClick()
            val search=ui.onNode(hasSetTextAction() and hasText("Search hosts"))
            search.performTextInput("devELop")
            ui.onNodeWithText("Tokyo gateway").assertDoesNotExist()
            ui.onNodeWithText("Development").assertIsDisplayed()
            search.performTextReplacement("gateway.example")
            ui.onNodeWithText("Development").assertDoesNotExist()
            ui.onNodeWithText("Tokyo gateway").assertIsDisplayed()
            search.performTextClearance()
            capture("saved-dark")
            ui.runOnIdle {dark=false}
            capture("saved-light")
            ui.onNodeWithContentDescription("Connect Development").performClick()
            ui.runOnIdle {
                assertEquals(1,opened)
                assertEquals(setOf(target.id),prefs.getStringSet("connected_servers",emptySet()))
            }
        } finally {
            ui.runOnUiThread {store.clear()}
            app.deleteSharedPreferences(name)
        }
    }

    @Test fun oldSshProfileRequiresExplicitSetupAndSaveOnlyDoesNotDial() {
        val preferenceName="hosts-ui-${System.nanoTime()}"
        val store=ViewModelStore()
        lateinit var model: RexModel
        val listener=ServerSocket(0).apply {soTimeout=500}
        val endpoint="ssh://dev@127.0.0.1:${listener.localPort}"
        val prefs=app.getSharedPreferences(preferenceName,0)
        val oldHost=JSONObject().put("id","old").put("label","Development").put("endpoint",endpoint)
            .put("ssh",JSONObject().put("credentialRef","old-key").put("jumpHost",JSONObject().put("host","gateway.example")))
        prefs.edit().putString("servers",JSONArray().put(oldHost).toString()).putString("active_server","old")
            .putStringSet("connected_servers",setOf("old")).commit()
        ui.runOnUiThread {model=RexModel(app,preferenceName);store.put("hosts",model)}
        try {
            var opened=0
            ui.setContent {RexTheme(true,ThemeCatalog.defaults[0]) {Surface(Modifier.fillMaxSize()) {
                HostsPanel(model,denyPermission,onSettings={},onOpen={opened++})
            }}}
            ui.runOnIdle {
                assertTrue(model.servers.single().needsSshSetup)
                assertTrue(model.forwardServers().isEmpty())
                assertTrue(BackgroundAlerts.servers(prefs).isEmpty())
                model.connectServer("old")
                assertEquals("",model.activeServerId)
            }
            ui.onNodeWithText("Development").performClick()
            ui.onNodeWithText("Set up this host again.",substring=true).assertIsDisplayed()
            capture("go-reconfigure-editor")
            ui.onNodeWithText("Save only").performClick()
            ui.waitUntil(10000) {!model.servers.single().needsSshSetup}
            ui.runOnIdle {
                assertEquals(endpoint,model.servers.single().endpoint)
                assertEquals(0,opened)
                assertTrue(prefs.getStringSet("connected_servers",emptySet()).orEmpty().isEmpty())
            }
            try {listener.accept().use {fail("Old profile or Save only opened an SSH socket")}}
            catch(_: SocketTimeoutException) { /* No socket should be opened. */ }
            ui.onNodeWithContentDescription("Connect Development").assertIsDisplayed()
        } finally {
            listener.close()
            ui.runOnUiThread {model.servers.toList().forEach {model.forgetServer(it.id)};store.clear()}
            app.deleteSharedPreferences(preferenceName)
        }
    }

    @Test fun firstHostCanCreateAndSelectAGatewayBeforeFinishingTheTargetAddress() {
        val preferenceName="hosts-first-jump-ui-${System.nanoTime()}"
        val store=ViewModelStore()
        val suffix=System.nanoTime()
        val gateway="ssh://ubuntu@gateway-$suffix.invalid"
        val target="ssh://dev@target-$suffix.invalid"
        lateinit var model: RexModel
        ui.runOnUiThread {model=RexModel(app,preferenceName);store.put("hosts",model)}
        try {
            var closed=false
            ui.setContent {RexTheme(true,ThemeCatalog.defaults[0]) {Surface(Modifier.fillMaxSize()) {
                SavedHostEditor(model,denyPermission,onClose={closed=true})
            }}}
            val address=ui.onNode(hasSetTextAction() and hasText("Host address"))
            val name=ui.onNode(hasSetTextAction() and hasText("Name"))
            ui.onNodeWithText("Add jump host").assertExists()
            name.performTextInput("Private target")
            address.performTextInput("ssh://dev@")
            address.performImeAction()
            ui.onNodeWithText("Add jump host").performScrollTo().performClick()
            ui.onNodeWithText("Connect").assertDoesNotExist()
            name.performTextInput("Gateway")
            address.performTextInput("https://gateway.invalid")
            ui.onNodeWithText("Save only").assertIsNotEnabled()
            address.performTextReplacement(gateway)
            address.performImeAction()
            ui.onNodeWithText("Save only").performClick()
            ui.waitUntil(10000) {model.servers.singleOrNull()?.relayOnly==true}
            ui.onNodeWithText("Via Gateway").performScrollTo().assertIsDisplayed()
            name.assertTextContains("Private target")
            address.assertTextContains("ssh://dev@")
            address.performTextReplacement("ssh://dev@gateway-$suffix.invalid:22")
            ui.onNodeWithText("Save only").assertIsNotEnabled()
            address.performTextReplacement(target)
            address.performImeAction()
            ui.onNodeWithText("Save only").performClick()
            ui.waitUntil(10000) {model.servers.size==2}
            ui.runOnIdle {
                assertTrue(closed)
                assertEquals(gateway,NetworkSettings.jumpEndpoint(target))
                assertEquals("Private target",model.servers.single {it.canConnect}.label)
            }
        } finally {
            ui.runOnUiThread {model.servers.filterNot {it.relayOnly}.forEach {model.forgetServer(it.id)}}
            ui.waitUntil(10000) {NetworkSettings.jumpEndpoint(target)==null}
            ui.runOnUiThread {model.servers.toList().forEach {model.forgetServer(it.id)};store.clear()}
            app.deleteSharedPreferences(preferenceName)
        }
    }

    @Test fun savesAJumpOnlyHostAndReusesItFromTheTargetEditor() {
        val preferenceName="hosts-jump-ui-${System.nanoTime()}"
        val prefs=app.getSharedPreferences(preferenceName,0)
        val store=ViewModelStore()
        val listener=ServerSocket(0).apply {soTimeout=500}
        val gateway="ssh://ubuntu@127.0.0.1:${listener.localPort}"
        val target="ssh://dev@ci-target-${listener.localPort}.invalid"
        lateinit var model: RexModel
        ui.runOnUiThread {model=RexModel(app,preferenceName);store.put("hosts",model)}
        try {
            var opened=0
            ui.setContent {RexTheme(true,ThemeCatalog.defaults[0]) {Surface(Modifier.fillMaxSize()) {
                HostsPanel(model,denyPermission,onSettings={},onOpen={opened++})
            }}}
            fun newHost(name: String,url: String) {
                ui.onNodeWithContentDescription("Add remote host").performClick()
                ui.onNode(hasSetTextAction() and hasText("Name")).performTextInput(name)
                val field=ui.onNode(hasSetTextAction() and hasText("Host address"))
                field.performTextInput(url)
                field.performImeAction()
                ui.onNodeWithText("Advanced").performScrollTo().performClick()
            }
            ui.onNodeWithText("Discover Tailscale devices").performClick()
            ui.onNodeWithText("Discover your tailnet").assertIsDisplayed()
            ui.onNodeWithText("Close").performScrollTo().performClick()
            newHost("Tokyo gateway",gateway)
            ui.onNodeWithContentDescription("Jump host only").performScrollTo().performClick()
            ui.onNodeWithText("Connect").assertDoesNotExist()
            capture("jump-only-editor")
            ui.onNodeWithText("Save only").performClick()
            ui.waitUntil(10000) {model.servers.any {it.relayOnly}}
            ui.onNodeWithText("SSH jump hosts").assertIsDisplayed()
            ui.onNodeWithContentDescription("Connect Tokyo gateway").assertDoesNotExist()
            newHost("Private target",target)
            ui.onNodeWithText("Choose a saved SSH host").performScrollTo().performClick()
            ui.onNodeWithText("Choose jump host").assertIsDisplayed()
            capture("jump-picker")
            ui.onNode(hasText("Tokyo gateway") and hasAnyAncestor(isDialog())).performClick()
            ui.onNodeWithText("Via Tokyo gateway").assertIsDisplayed()
            ui.onNodeWithText("Connection network").assertDoesNotExist()
            capture("target-via-jump")
            ui.onNodeWithText("Save only").performClick()
            ui.waitUntil(10000) {model.servers.size==2}
            ui.runOnIdle {
                assertEquals(gateway,NetworkSettings.jumpEndpoint(target))
                val jump=model.servers.single {it.relayOnly}
                assertEquals(listOf(target),model.forwardServers().map {it.profile.endpoint})
                assertNotNull(model.forgetServer(jump.id))
                model.connectServer(jump.id)
                assertEquals(0,opened)
                assertTrue(prefs.getStringSet("connected_servers",emptySet()).orEmpty().isEmpty())
            }
            try {listener.accept().use {fail("Saving or selecting a jump-only host opened an SSH socket")}}
            catch(_: SocketTimeoutException) { /* Save only never connects. */ }
        } finally {
            listener.close()
            ui.runOnUiThread {model.servers.filterNot {it.relayOnly}.forEach {model.forgetServer(it.id)}}
            ui.waitUntil(10000) {NetworkSettings.jumpEndpoint(target)==null}
            ui.runOnUiThread {model.servers.toList().forEach {model.forgetServer(it.id)};store.clear()}
            app.deleteSharedPreferences(preferenceName)
        }
    }

    @Test fun tailscaleExplainsDiscoveryAndBlocksIneligibleDevices() {
        var sheet by mutableStateOf(true)
        var selected: TailscaleDevice?=null
        val devices=listOf(
            TailscaleDevice("a","Build workstation","build.example.ts.net","100.64.0.9","linux",true,false,true,false),
            TailscaleDevice("b","Restricted server","restricted.example.ts.net","100.64.0.10","linux",false,true,true,true),
        )
        ui.setContent {RexTheme(true,ThemeCatalog.defaults[0]) {
            Surface(Modifier.fillMaxSize()) {
                if(sheet) TailscaleSheet({sheet=false},{selected=it})
                else androidx.compose.foundation.layout.Column {TailscaleDeviceList(devices) {selected=it}}
            }
        }}
        ui.onNodeWithText("Discover your tailnet").assertIsDisplayed()
        ui.onNodeWithText("Find devices").performScrollTo().assertIsNotEnabled()
        capture("tailscale-settings")
        ui.runOnIdle {sheet=false}
        ui.onNodeWithText("Restricted server").assertIsNotEnabled()
        ui.onNodeWithText("Build workstation").performClick()
        ui.runOnIdle {assertEquals("a",selected!!.id)}
    }

}
