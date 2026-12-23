package dev.shulhi.rex

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URI

@Composable internal fun EmptyServerContent(onAdd: ()->Unit,onScan: ()->Unit,onSettings: (()->Unit)?=null,
    onDiscover: (()->Unit)?=null) {
    val canScan=hasQrCamera()
    val colors=MaterialTheme.colorScheme
    val manualLabel="Add remote host manually"
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val viewportHeight=maxHeight
        Column(
            Modifier.align(Alignment.Center).widthIn(max=360.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).heightIn(min=viewportHeight)
                .padding(horizontal=24.dp,vertical=32.dp),
            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center,
        ) {
            Image(painterResource(R.drawable.rexlink_dinosaur),contentDescription=null,modifier=Modifier.size(120.dp))
            Spacer(Modifier.height(16.dp))
            Text("Welcome to Rexling",Modifier.semantics {heading()},
                style=SettingsType.title.copy(fontSize=26.sp,lineHeight=31.sp),textAlign=TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(if(canScan) "Scan the QR code in Rex’s Tailscale settings or enter your host address."
                else "Enter your Rex host address to get started.",
                style=SettingsType.body,color=colors.onSurfaceVariant,textAlign=TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if(canScan) {
                Button(onClick=onScan,modifier=Modifier.heightIn(min=48.dp)) {ScanServerLabel()}
                Spacer(Modifier.height(4.dp))
                TextButton(onClick=onAdd) {Text(manualLabel,style=SettingsType.section,textAlign=TextAlign.Center)}
            } else Button(onClick=onAdd,modifier=Modifier.heightIn(min=48.dp)) {
                Text(manualLabel,style=SettingsType.section,textAlign=TextAlign.Center)
            }
            if(onDiscover!=null) TextButton(onClick=onDiscover) {Text("Discover Tailscale devices",style=SettingsType.section)}
        }
        if(onSettings!=null) ChromeButton(ChromeIcon.SETTINGS,"Settings",
            modifier=Modifier.align(Alignment.TopEnd).padding(8.dp),onClick=onSettings)
    }
}

@Composable private fun hasQrCamera(): Boolean {
    val context=LocalContext.current
    return remember(context) {context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)}
}

@Composable private fun ScanServerLabel() {
    ChromeSymbol(ChromeIcon.SCAN_QR,Modifier.size(18.dp),color=LocalContentColor.current)
    Spacer(Modifier.width(8.dp))
    Text("Pair via QR Code")
}

@Composable internal fun ServersSheet(model: RexModel,requestLocalNetwork: LocalNetworkRequest,
    hazeState: HazeState?=null,onDismiss: ()->Unit) {
    HostsContent(model,requestLocalNetwork,hazeState,onDismiss,onOpen=onDismiss)
}

@Composable internal fun HostsPanel(model: RexModel,requestLocalNetwork: LocalNetworkRequest,onSettings: ()->Unit,
    modifier: Modifier=Modifier,onOpen: ()->Unit={}) {
    Column(modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        HostsContent(model,requestLocalNetwork,hazeState=null,onDismiss=onSettings,onOpen=onOpen,home=true)
    }
}

@Composable private fun HostsContent(model: RexModel,requestLocalNetwork: LocalNetworkRequest,hazeState: HazeState?,
    onDismiss: ()->Unit,onOpen: ()->Unit,home: Boolean=false) {
    var editingId by rememberSaveable {mutableStateOf<String?>(null)}
    var editor by rememberSaveable {mutableStateOf(false)}
    var discover by rememberSaveable {mutableStateOf(false)}
    var search by rememberSaveable {mutableStateOf("")}
    val scroll=rememberLazyListState()
    val subtitle="${model.connectedCount} of ${model.servers.count {it.canConnect}} connected"
    val activity=model.activitySources.associateBy {it.server.id}
    fun edit(id: String?,discovery: Boolean=false) {editingId=id;discover=discovery;editor=true}
    val list: @Composable ColumnScope.()->Unit={
        val size=if(home) Modifier.weight(1f) else Modifier.weight(1f,fill=false).heightIn(max=560.dp)
        LazyColumn(Modifier.fillMaxWidth().then(size),state=scroll,
            contentPadding=PaddingValues(start=16.dp,end=16.dp,top=LocalSettingsHeaderInset.current+8.dp,bottom=28.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            if(model.servers.isNotEmpty()) item {
                OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),label={Text("Search hosts")},singleLine=true)
            }
            val matching=model.servers.filter {it.label.contains(search,true) || it.endpoint.contains(search,true)}
            if(matching.isEmpty()) item {
                Text(if(model.servers.isEmpty()) "Add a remote host to get started." else "No matching hosts.",
                    Modifier.padding(vertical=12.dp),style=SettingsType.paneDetail,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for((title,group) in listOf(
                "Rex hosts" to matching.filter {it.canConnect},
                "SSH jump hosts" to matching.filter {it.relayOnly && !it.needsSshSetup},
                "Old SSH hosts · setup required" to matching.filter {it.needsSshSetup},
            )) {
                if(group.isNotEmpty() && matching.any {!it.canConnect}) item {
                    Text(title,Modifier.padding(vertical=8.dp).semantics {heading()},style=SettingsType.section)
                }
                items(group,key={it.id}) {server->
                    val source=activity[server.id]?.takeIf {it.connected}
                    ServerDrawerRow(
                        server,model.serverStatuses[server.id] ?: ServerStatus(),server.id==model.activeServerId,
                        feedback=if(server.canConnect) model.hostConnectionFeedback(server.id) else null,
                        onRetry={model.retryServer(server.id,manual=true)},
                        unread=source?.items?.any {it.notifiable && it.key !in source.seen}==true,
                        working=source?.items?.any {it.state==ActivityState.WORKING}==true,
                        onEdit={edit(server.id)},
                        onOpen={
                            model.connectServer(server.id,onPermissionRequired={requestLocalNetwork({},{})})
                            onOpen()
                        },
                    )
                }
            }
            item {TextButton(onClick={edit(null,discovery=true)}) {Text("Discover Tailscale devices")}}
        }
    }
    if(home) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start=16.dp,end=8.dp,top=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Remote hosts",style=SettingsType.title,modifier=Modifier.semantics {heading()})
                    Text(subtitle,style=SettingsType.detail,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ChromeButton(ChromeIcon.ADD,"Add remote host") {edit(null)}
                ChromeButton(ChromeIcon.SETTINGS,"Settings",onClick=onDismiss)
            }
            list()
        }
    } else if(!editor) SettingsDrawer("Remote hosts","Close remote hosts",onDismiss,hazeState,subtitle=subtitle,
        scrollUnderHeader=true,headerActions={ChromeButton(ChromeIcon.ADD,"Add remote host") {edit(null)}},content=list)
    if(editor) {
        val server=model.servers.firstOrNull {it.id==editingId}
        SavedHostEditor(model,requestLocalNetwork,server=server,hazeState=hazeState,discoverOnOpen=discover,
            onConnect={if(home) onOpen()},onClose={editor=false})
    }
}

@Composable internal fun SavedHostEditor(model: RexModel,requestLocalNetwork: LocalNetworkRequest,
    server: ServerProfile?=null,hazeState: HazeState?=null,scanOnOpen: Boolean=false,discoverOnOpen: Boolean=false,
    onConnect: ()->Unit={},onClose: ()->Unit) {
    var discovering by rememberSaveable {mutableStateOf(discoverOnOpen)}
    var suggestion by remember {mutableStateOf<TailscaleDevice?>(null)}
    if(discovering) {
        TailscaleSheet(onDismiss=onClose,onChoose={suggestion=it;discovering=false})
        return
    }
    val id=server?.id
    ServerEditor(server,onClose,status=model.serverStatuses[id] ?: ServerStatus(),suggestion=suggestion,hosts=model.servers,
        onRemove=server?.let {profile->{model.forgetServer(profile.id)}},
        onDisconnect=server?.takeIf {it.canConnect}?.let {profile->{model.disconnectServer(profile.id)}},
        requestLocalNetwork=requestLocalNetwork,scanOnOpen=scanOnOpen,hazeState=hazeState,
        validateEndpoint=model::validateHostEndpoint,
        onSaveOnly={hostId,label,url,icon,relayOnly->model.saveServer(hostId,label,url,icon,connect=false,relayOnly=relayOnly)},
        onSave={label,url,icon->
            model.saveServer(id,label,url,icon,onPermissionRequired={requestLocalNetwork({},{})}).also {if(it==null) onConnect()}
        })
}

@Composable internal fun ServerDrawerRow(
    server: ServerProfile,status: ServerStatus,selected: Boolean,unread: Boolean,working: Boolean,
    onEdit: ()->Unit,
    feedback: ConnectionFeedback?=connectionFeedback(status.phase,null,status.error),onRetry: (() -> Unit)?=null,
    onOpen: (() -> Unit)?=null,
) {
    val colors=MaterialTheme.colorScheme
    val connecting=feedback?.kind?.working==true
    val failed=feedback?.kind?.failed==true || feedback?.kind==ConnectionNoticeKind.PERMISSION
    val inactive=!status.connected && !connecting && !failed
    val connection=when {
        server.needsSshSetup -> "Setup required"
        server.relayOnly -> "Jump host only"
        else -> feedback?.kind?.title ?: when(status.phase) {
            "connected" -> "Connected"
            "paused" -> "Paused"
            else -> "Disconnected"
        }
    }
    val accessibilityStatus=listOfNotNull(connection,"Viewing".takeIf {selected},"Working".takeIf {working},
        "Unread activity".takeIf {unread}).joinToString(", ")
    val labelColor=if(inactive && !selected) colors.onSurfaceVariant else colors.onSurface
    val rowBackground=colors.surfaceVariant.copy(alpha=if(selected) .8f else .35f).compositeOver(colors.surface)
    val dark=LocalTerminalPalette.current.dark
    val connectionColor=when {
        status.connected -> if(dark) Color(0xff73cd87) else Color(0xff217638)
        connecting -> if(dark) Color(0xffedbc74) else Color(0xff955a0c)
        failed -> colors.error
        else -> colors.outline
    }
    Row(Modifier.fillMaxWidth().heightIn(min=64.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(rowBackground)
        // Let a horizontal drag cancel the row tap.
        .pointerInput(Unit) {detectHorizontalDragGestures {_,_->}}
        .clickable(role=Role.Button,onClickLabel="Edit host",onClick=onEdit)
        .semantics {
            contentDescription="Host ${server.label}"
            stateDescription=accessibilityStatus
        }
        .padding(start=8.dp,end=12.dp,top=10.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        Box(Modifier.width(3.dp).height(22.dp)
            .then(if(selected) Modifier.background(colors.primary,RoundedCornerShape(2.dp)) else Modifier))
        Box(Modifier.size(36.dp),contentAlignment=Alignment.Center) {
            Box(Modifier.size(22.dp)) {
                ServerGlyph(server.icon,Modifier.matchParentSize(),if(selected || working) colors.primary else labelColor)
                if(unread) ServerIconDot(colors.primary,rowBackground,Modifier.align(Alignment.TopEnd).offset(x=2.dp,y=(-2).dp))
                ServerIconDot(connectionColor,rowBackground,Modifier.align(Alignment.BottomEnd).offset(x=2.dp,y=2.dp))
            }
        }
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(server.label,Modifier.weight(1f),style=SettingsType.paneTitle,
                    color=if(selected) colors.primary else labelColor,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(connection,
                    Modifier.widthIn(max=118.dp),style=SettingsType.paneDetail,
                    color=if(failed) colors.error else colors.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            Text(server.endpoint,style=SettingsType.paneDetail,fontFamily=MonoUi,color=colors.onSurfaceVariant,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            if(status.connected && status.version.isNotBlank()) {
                Text("Rex ${status.version}",style=SettingsType.paneDetail,color=colors.onSurfaceVariant,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(feedback!=null && feedback.kind.failed && onRetry!=null) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(feedback.detail.orEmpty(),Modifier.weight(1f),style=SettingsType.paneDetail,
                        color=colors.error,maxLines=2,overflow=TextOverflow.Ellipsis)
                    OutlinedButton(onClick=onRetry,contentPadding=PaddingValues(horizontal=12.dp)) {
                        Text("Retry",style=SettingsType.paneDetail)
                    }
                }
            } else feedback?.detail?.let {detail->
                Text(detail,style=SettingsType.paneDetail,color=if(failed) colors.error else colors.onSurfaceVariant,
                    maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            if(onOpen!=null && server.canConnect && !connecting) {
                val action=if(status.connected) "Open" else "Connect"
                TextButton(onClick=onOpen,modifier=Modifier.semantics {contentDescription="$action ${server.label}"}) {
                    Text(action,style=SettingsType.section)
                }
            }
        }
        ChromeSymbol(ChromeIcon.CHEVRON,Modifier.size(18.dp).graphicsLayer {rotationZ=-90f},colors.onSurfaceVariant)
    }
}

@Composable private fun ServerIconDot(color: Color,background: Color,modifier: Modifier) {
    Box(modifier.size(10.dp).border(1.5.dp,background,CircleShape).background(color,CircleShape))
}

@Composable internal fun ServerEditor(
    server: ServerProfile?,onClose: ()->Unit,status: ServerStatus=ServerStatus(),
    onRemove: (() -> String?)?=null,requestLocalNetwork: LocalNetworkRequest={_,denied->denied()},
    scanOnOpen: Boolean=false,hazeState: HazeState?=null,onDisconnect: (() -> Unit)?=null,
    suggestion: TailscaleDevice?=null,hosts: List<ServerProfile> = emptyList(),
    creatingJump: Boolean=false,validateEndpoint: (String?,String)->String?={_,_->null},
    onSaveOnly: ((String?,String,String,ServerIcon,Boolean)->String?)?=null,
    onSave: (String,String,ServerIcon)->String?,
) {
    val networkStatus by NetworkSettings.status.collectAsState()
    val savedRoute=remember(server?.endpoint) {NetworkSettings.directRoute(server?.endpoint.orEmpty())}
    val savedTailnet=remember(server?.endpoint) {NetworkSettings.directTailnetProfile(server?.endpoint.orEmpty())}
    var ownTailnet by rememberSaveable(server?.id) {mutableStateOf(java.util.UUID.randomUUID().toString())}
    val legacyTailnet=server!=null && savedRoute==ServerNetworkRoute.BUILTIN && savedTailnet.isEmpty()
    var tailnet by rememberSaveable(server?.id) {mutableStateOf(if(legacyTailnet) "" else savedTailnet.ifEmpty {ownTailnet})}
    val savedKey=remember(server?.endpoint) {NetworkSettings.selectedKey(server?.endpoint.orEmpty())}
    val savedJump=remember(server?.endpoint) {server?.let {NetworkSettings.jumpEndpoint(it.endpoint)}}
    var jump by rememberSaveable(server?.id) {mutableStateOf(savedJump)}
    var jumpOpen by remember {mutableStateOf(false)}
    var addingJump by rememberSaveable(server?.id) {mutableStateOf(false)}
    var relayOnly by rememberSaveable(server?.id) {mutableStateOf(creatingJump || server?.relayOnly==true)}
    var name by rememberSaveable(server?.id) {mutableStateOf(server?.label ?: suggestion?.label.orEmpty())}
    var endpoint by rememberSaveable(server?.id) {mutableStateOf(server?.endpoint ?: suggestion?.let {
        URI("ssh","",it.address,-1,null,null,null).toASCIIString()
    }.orEmpty())}
    var icon by rememberSaveable(server?.id) {mutableStateOf(server?.icon ?: ServerIcon.GLOBE)}
    var error by remember {mutableStateOf<String?>(null)}
    var nameError by remember {mutableStateOf<String?>(null)}
    var route by rememberSaveable(server?.id) {mutableStateOf(savedRoute)}
    var selectedKey by rememberSaveable(server?.id) {mutableStateOf(savedKey)}
    val adding=server==null
    var advanced by rememberSaveable(server?.id) {mutableStateOf(!adding || creatingJump)}
    var addressFocused by remember {mutableStateOf(false)}
    var addressEdited by rememberSaveable(server?.id) {mutableStateOf(false)}
    var retryCheck by remember {mutableIntStateOf(0)}
    var networkOpen by rememberSaveable {mutableStateOf(false)}
    var confirmation by remember(server?.id) {mutableStateOf<ServerConfirmation?>(null)}
    var removalError by remember {mutableStateOf<String?>(null)}
    var savingWithConnect by remember {mutableStateOf<Boolean?>(null)}
    val busy=savingWithConnect!=null
    val permissionGranted by LocalNetworkPermission.granted.collectAsState()
    val scope=rememberCoroutineScope()
    val scroll=rememberScrollState()
    val colors=MaterialTheme.colorScheme
    val address=remember(endpoint) {runCatching {ServerProfile.normalizeEndpoint(endpoint)}}
    val normalized=address.getOrNull()
    val ssh=normalized?.startsWith("ssh://")==true
    val sshDraft=endpoint.trimStart().let {"ssh://".startsWith(it,ignoreCase=true) || it.startsWith("ssh://",ignoreCase=true)}
    val jumpOnly=creatingJump || ssh && relayOnly
    val chosenJump=jump.takeIf {sshDraft && !relayOnly}
    val addressError=when {
        creatingJump && normalized!=null && !ssh -> "Enter an SSH address such as ssh://user@gateway"
        ssh && chosenJump!=null && sameSshHost(normalized,chosenJump) -> "Choose a different SSH host as the jump host"
        else -> address.exceptionOrNull()?.message?.takeIf {addressEdited && !addressFocused && endpoint.isNotBlank()}
    }
    val usedAsJump=server!=null && NetworkSettings.isUsedAsJump(server.endpoint)
    val jumpHost=chosenJump?.let {url->hosts.firstOrNull {it.endpoint==url && !it.needsSshSetup}}
    val checkRoute=chosenJump?.let(NetworkSettings::directRoute) ?: route
    val checkTailnet=chosenJump?.let(NetworkSettings::directTailnetProfile) ?: tailnet
    val tailnetState=NetworkSettings.tailnetStatus(networkStatus,checkTailnet).optJSONObject("tailscale")
        ?.optString("BackendState").orEmpty().ifBlank {"Off"}
    val tailnetConnected=tailnetState=="Running"
    val reachable=!jumpOnly && status.connected && normalized!=null && normalized==server?.endpoint &&
        chosenJump==savedJump && (!ssh || selectedKey==savedKey) &&
        (chosenJump!=null || route==savedRoute && (route!=ServerNetworkRoute.BUILTIN || tailnet==savedTailnet))

    val checkAllowed=normalized!=null && addressError==null && !busy && !networkOpen && !jumpOpen && !addingJump &&
        !jumpOnly && server?.needsSshSetup!=true && (chosenJump==null || jumpHost!=null)
    val checkingKey=selectedKey.takeIf {ssh}
    var urlCheck by remember(normalized,checkRoute,checkingKey,chosenJump,checkAllowed,checkTailnet,tailnetConnected) {
        mutableStateOf<ServerUrlCheck>(ServerUrlCheck.Editing)
    }
    LaunchedEffect(normalized,checkRoute,checkingKey,chosenJump,checkAllowed,checkTailnet,tailnetConnected,reachable,permissionGranted,retryCheck) {
        if(normalized==null || !checkAllowed || reachable) return@LaunchedEffect
        if(urlCheck!=ServerUrlCheck.Checking) delay(700)
        if(checkRoute==ServerNetworkRoute.BUILTIN && !tailnetConnected) {
            urlCheck=ServerUrlCheck.Error("Connect to built-in Tailscale first")
        } else {
            urlCheck=ServerUrlCheck.Checking
            urlCheck=NetworkSettings.checkServer(normalized,checkRoute,checkingKey,chosenJump,checkTailnet)
        }
    }
    val urlState=if(reachable) ServerUrlCheck.Reachable(status.version) else urlCheck

    fun openTailnet() {networkOpen=true}

    fun save(connect: Boolean=true,checkPermission: Boolean=true) {
        if(savingWithConnect!=null) return
        val target=runCatching {ServerProfile.normalizeEndpoint(endpoint)}.getOrElse {error=it.message;return}
        validateEndpoint(server?.id,target)?.let {error=it;return}
        // A QR result can change endpoint and route before Compose recomposes the draft.
        val usesSsh=target.startsWith("ssh://")
        val requestedJump=jump.takeIf {usesSsh && !relayOnly}
        if(usedAsJump && server.endpoint!=target) {error="Remove this jump host from its targets before changing its URL";return}
        if(usesSsh && relayOnly && !URI(target).path.isNullOrEmpty()) {error="A jump-only host needs ssh://user@host without a Rex socket path";return}
        if(requestedJump!=null && jumpHost==null) {error="Choose a saved SSH host before saving";return}
        if(requestedJump==null && route==ServerNetworkRoute.BUILTIN && tailnet.isNotEmpty() && !tailnetConnected &&
            (connect || !NetworkSettings.tailnetEnabled(tailnet))) {
            openTailnet()
            return
        }
        val profile=runCatching {ServerProfile.create(name,target,icon=icon)}.getOrElse {nameError=it.message;return}
        val requestedRoute=if(requestedJump==null) route else ServerNetworkRoute.PHONE
        val requestedTailnet=tailnet.takeIf {requestedRoute==ServerNetworkRoute.BUILTIN} ?: savedTailnet
        val requestedKey=selectedKey.takeIf {usesSsh}
        val firstRoute=requestedJump?.let(NetworkSettings::directRoute) ?: requestedRoute
        savingWithConnect=connect
        error=null
        scope.launch {
            if(connect && checkPermission && NetworkSettings.requiresLocalNetworkPermission(target,firstRoute,requestedJump)) {
                requestLocalNetwork(
                    {savingWithConnect=null;save(checkPermission=false)},
                    {savingWithConnect=null;error="Allow local network access to connect to this host."})
                return@launch
            }
            val previousRoute=NetworkSettings.directRoute(target)
            val previousTailnet=NetworkSettings.directTailnetProfile(target)
            val previousKey=NetworkSettings.selectedKey(target)
            val previousJump=NetworkSettings.jumpEndpoint(target)
            var committed=false
            try {
                error=NetworkSettings.saveHost(target,requestedRoute,requestedKey,requestedJump,requestedTailnet) ?:
                    if(connect) onSave(profile.label,target,profile.icon)
                    else requireNotNull(onSaveOnly)(server?.id,profile.label,target,profile.icon,usesSsh && relayOnly)
                committed=error==null
            } catch(cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch(failure: Exception) {
                error=failure.message ?: "Could not save remote host"
            } finally {
                if(!committed) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    NetworkSettings.saveHost(target,previousRoute,previousKey,previousJump,previousTailnet)
                }
                savingWithConnect=null
            }
            if(committed) onClose()
        }
    }

    val canScan=adding && !creatingJump && hasQrCamera()
    val focus=LocalFocusManager.current
    val scanner=rememberLauncherForActivityResult(ScanContract()) {result->
        val payload=result.contents ?: return@rememberLauncherForActivityResult
        val address=scannedServerAddress(payload)
        if(address==null) {
            error="Use the address QR code from Rex’s Tailscale settings."
        } else {
            val host=URI(address).host
            if(name.isBlank()) name=host.substringBefore('.').take(64)
            endpoint=address
            route=ServerNetworkRoute.PHONE
            jump=null
            relayOnly=false
            save()
        }
    }
    fun scan() {
        focus.clearFocus()
        error=null
        scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            .setPrompt("Scan the Rex Tailscale QR code").setBeepEnabled(false).setOrientationLocked(false))
    }
    var openedScanner by rememberSaveable {mutableStateOf(false)}
    LaunchedEffect(scanOnOpen,canScan) {
        if(scanOnOpen && canScan && !openedScanner) {
            openedScanner=true
            scan()
        }
    }

    if(networkOpen) {
        NetworkSheet(tailnetProfile=tailnet,connectionLabel=name.trim(),newConnectionId=ownTailnet,
            onUseConnection={id->
                tailnet=id
                if(id==ownTailnet) ownTailnet=java.util.UUID.randomUUID().toString()
                networkOpen=false
            },onClose={networkOpen=false})
        return
    }

    if(addingJump && onSaveOnly!=null) {
        ServerEditor(null,{addingJump=false},hazeState=hazeState,creatingJump=true,
            validateEndpoint={id,url->
                if(normalized!=null && sameSshHost(normalized,url)) "Choose a different SSH host as the jump host"
                else validateEndpoint(id,url)
            },
            onSaveOnly={id,label,url,icon,only->
                onSaveOnly(id,label,url,icon,only).also {if(it==null) {jump=url;error=null}}
            },onSave=onSave)
        return
    }

    val title=if(creatingJump) "Add jump host" else if(adding) "Add remote host" else "Edit remote host"
    SettingsDrawer(title,"Close remote host editor",onClose,
        onBack=onClose,backDescription=if(adding) "Back from $title" else "Back to remote hosts",
        surfaceColor=colors.surface,showClose=false,dismissEnabled=!busy,headerActions={
            if(canScan) ChromeButton(ChromeIcon.SCAN_QR,"Pair via QR Code",enabled=!busy,onClick=::scan)
        }) {
        Column(Modifier.fillMaxWidth().weight(1f,fill=false).heightIn(max=560.dp).settingsVerticalScroll(scroll)
            .padding(horizontal=16.dp).padding(top=6.dp,bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(16.dp)) {
            if(adding) Text(if(creatingJump) "Enter the gateway address as ssh://user@gateway." else "Connect to Rex with a host address.",Modifier.fillMaxWidth(),
                style=SettingsType.body,color=colors.onSurfaceVariant,textAlign=TextAlign.Center)

            val fieldColors=TextFieldDefaults.colors(
                focusedContainerColor=Color.Transparent,unfocusedContainerColor=Color.Transparent,
                disabledContainerColor=Color.Transparent,errorContainerColor=Color.Transparent,
                focusedIndicatorColor=Color.Transparent,unfocusedIndicatorColor=Color.Transparent,
                disabledIndicatorColor=Color.Transparent,errorIndicatorColor=Color.Transparent,
            )
            SettingsCard(Modifier.fillMaxWidth(),compact=false) {
                Column {
                    TextField(endpoint,{endpoint=it;addressEdited=true;error=null},
                        Modifier.fillMaxWidth().onFocusChanged {addressFocused=it.isFocused},
                        label={Text("Host address")},enabled=!busy,singleLine=true,colors=fieldColors,
                        isError=addressError!=null || urlState is ServerUrlCheck.Error || urlState==ServerUrlCheck.SshHostKeyChanged,
                        textStyle=SettingsType.body.copy(fontFamily=MonoUi),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Done),
                        placeholder={Text(if(creatingJump || chosenJump!=null) "ssh://user@host" else "https://host.tailnet.ts.net",style=SettingsType.detail,fontFamily=MonoUi)})
                    HorizontalDivider(Modifier.padding(horizontal=16.dp),color=colors.outlineVariant.copy(alpha=.55f))
                    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)) {
                        val formError=error ?: addressError
                        if(formError!=null) HostFormError(formError)
                        else if(endpoint.startsWith("ssh://@")) Text("Enter the remote username before @.",style=SettingsType.detail)
                        else if(server?.needsSshSetup==true) Text("Set up this host again. Import a key and verify its fingerprint when connecting.",
                            style=SettingsType.detail,color=colors.primary)
                        else if(jumpOnly) Text("Assign an SSH key for forwarding. The gateway can run without Rex.",style=SettingsType.detail)
                        else if(chosenJump!=null && !ssh) Text("Enter the target address as ssh://user@host.",style=SettingsType.detail)
                        else ServerUrlStatus(urlState,onRetry={
                            urlCheck=ServerUrlCheck.Checking
                            retryCheck++
                        },canRetry=!busy && (checkRoute!=ServerNetworkRoute.BUILTIN || tailnetConnected))
                        if(urlState==ServerUrlCheck.LocalNetworkPermission) {
                            TextButton(enabled=!busy,onClick={requestLocalNetwork({error=null},{error="Local network access was denied. Allow it to check this host."})}) {
                                Text("Allow local network access",style=SettingsType.section)
                            }
                        }
                        if(!advanced && normalized!=null && chosenJump==null && route==ServerNetworkRoute.BUILTIN && !tailnetConnected) {
                            TextButton(enabled=!busy,onClick=::openTailnet) {
                                Text("Set up",style=SettingsType.section)
                            }
                        }
                    }
                }
            }

            SettingsSection("Host details",compact=false) {
                Row(Modifier.fillMaxWidth().padding(start=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    ServerIconPicker(icon,compact=true,enabled=!busy) {icon=it}
                    TextField(name,{name=it;nameError=null;error=null},Modifier.weight(1f),label={Text("Name")},singleLine=true,
                        enabled=!busy,isError=nameError!=null,textStyle=SettingsType.body,colors=fieldColors)
                }
                nameError?.let {message->
                    Box(Modifier.padding(start=16.dp,end=16.dp,bottom=10.dp)) {HostFormError(message)}
                }
            }

            if(sshDraft && !relayOnly && !usedAsJump && onSaveOnly!=null) SettingsSection("SSH jump host",compact=false) {
                Column(Modifier.padding(horizontal=16.dp,vertical=8.dp)) {
                    OutlinedButton(onClick={
                        focus.clearFocus()
                        if(hosts.isEmpty()) addingJump=true else jumpOpen=true
                    },enabled=!busy,modifier=Modifier.fillMaxWidth()) {
                        Text((jumpHost?.label ?: chosenJump)?.let {"Via $it"} ?: if(hosts.isEmpty()) "Add jump host" else "Choose a saved SSH host")
                    }
                    if(chosenJump!=null) Text("The jump host supplies the network route. The target uses its own SSH key.",
                        style=SettingsType.detail,color=colors.onSurfaceVariant)
                }
            }

            SettingsCard(Modifier.fillMaxWidth(),compact=false) {
                Column {
                    SettingsDisclosureHeader("Advanced",advanced,!busy,subtitle=checkRoute.label) {advanced=!advanced}
                    if(advanced) {
                        HorizontalDivider(Modifier.padding(horizontal=16.dp),color=colors.outlineVariant.copy(alpha=.55f))
                        if(ssh && !creatingJump && onSaveOnly!=null) Column(Modifier.padding(horizontal=16.dp,vertical=8.dp)) {
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text("Jump host only",Modifier.weight(1f),style=SettingsType.row)
                                Switch(relayOnly,{relayOnly=it;error=null},enabled=!busy,modifier=Modifier.semantics {contentDescription="Jump host only"})
                            }
                            if(usedAsJump) Text("Other hosts use this SSH login as a jump host.",style=SettingsType.detail,color=colors.onSurfaceVariant)
                        }
                        if(chosenJump==null) Column(Modifier.selectableGroup().padding(top=10.dp,bottom=4.dp)) {
                            Text("Connection network",Modifier.padding(horizontal=16.dp),style=SettingsType.section)
                            for(choice in ServerNetworkRoute.entries) {
                                val selected=route==choice
                                val builtIn=choice==ServerNetworkRoute.BUILTIN
                                val showTailscaleAction=builtIn && selected
                                val statusBaseline=if(showTailscaleAction && tailnetConnected) LastBaseline else FirstBaseline
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp)
                                    .selectable(selected,enabled=!busy,role=Role.RadioButton) {
                                        route=choice
                                        error=null
                                    }.padding(horizontal=16.dp),
                                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                    RadioButton(selected,onClick=null,enabled=!busy)
                                    Column(Modifier.weight(1f).alignBy(statusBaseline).padding(vertical=6.dp),
                                        verticalArrangement=Arrangement.spacedBy(2.dp)) {
                                        Text(choice.label,style=SettingsType.row)
                                        Text(if(builtIn) "Use a tailnet IP or device name."
                                            else "Use this phone’s network and existing VPN.",
                                            style=SettingsType.detail,color=colors.onSurfaceVariant)
                                    }
                                    if(showTailscaleAction) {
                                        ServerEditorTailscaleStatus(tailnetState,!busy,
                                            Modifier.widthIn(max=144.dp).alignBy(statusBaseline),onManage=::openTailnet)
                                    }
                                }
                            }
                        }
                        if(ssh) {
                            HorizontalDivider(Modifier.padding(horizontal=16.dp),color=colors.outlineVariant.copy(alpha=.55f))
                            Box(Modifier.padding(horizontal=12.dp,vertical=8.dp)) {
                                SshKeyEditor(selectedKey,enabled=!busy) {selectedKey=it;error=null}
                            }
                        }
                    }
                }
            }
            if(onDisconnect!=null || onRemove!=null) {
                SettingsSection("Host actions",compact=false) {
                    if(onDisconnect!=null) SettingsActionRow(
                        "Disconnect",ChromeIcon.UNPLUG,enabled=!busy && status.maintained,
                    ) {
                        focus.clearFocus()
                        confirmation=ServerConfirmation.DISCONNECT
                    }
                    if(onDisconnect!=null && onRemove!=null) SettingsDivider()
                    if(onRemove!=null) SettingsActionRow(
                        "Remove host",ChromeIcon.DELETE,enabled=!busy,destructive=true,
                    ) {
                        focus.clearFocus()
                        removalError=null
                        confirmation=ServerConfirmation.REMOVE
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(top=4.dp,bottom=16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            val canSave=normalized!=null && addressError==null && !busy
            if(onSaveOnly!=null && !jumpOnly) OutlinedButton(onClick={save(connect=false)},enabled=canSave,
                modifier=Modifier.heightIn(min=48.dp)) {Text(if(savingWithConnect==false) "Saving…" else "Save only",style=SettingsType.row)}
            Button(onClick={save(connect=!jumpOnly)},enabled=canSave,modifier=Modifier.weight(1f).heightIn(min=48.dp)) {
                Text(when {
                    savingWithConnect==true -> if(adding) "Connecting…" else "Saving…"
                    busy && jumpOnly -> "Saving…"
                    jumpOnly -> "Save only"
                    adding -> "Connect"
                    onSaveOnly!=null -> "Save & connect"
                    else -> "Save"
                },style=SettingsType.row)
            }
        }
    }
    if(jumpOpen) JumpHostPicker(hosts.filter {
        it.id!=server?.id && !it.needsSshSetup && it.endpoint.startsWith("ssh://") &&
            (normalized==null || !sameSshHost(normalized,it.endpoint)) && NetworkSettings.jumpEndpoint(it.endpoint)==null
    },chosenJump,onClose={jumpOpen=false},onAdd={jumpOpen=false;addingJump=true},onSelect={jump=it;error=null;jumpOpen=false})
    if(server!=null) confirmation?.let {action->
        ServerConfirmationSheet(server,action,hazeState,removalError,onCancel={confirmation=null},onConfirm={
            when(action) {
                ServerConfirmation.DISCONNECT -> {confirmation=null;onDisconnect?.invoke()}
                ServerConfirmation.REMOVE -> {
                    removalError=onRemove?.invoke()
                    if(removalError==null) {confirmation=null;onClose()}
                }
            }
        })
    }
}

@Composable internal fun ServerEditorTailscaleStatus(state: String,enabled: Boolean,modifier: Modifier=Modifier,
    onManage: ()->Unit) {
    val colors=MaterialTheme.colorScheme
    val action=when(state) {
        "Off" -> "Set up"
        "Running" -> "Manage"
        "NeedsLogin" -> "Sign in"
        else -> "Open Tailscale"
    }
    val touchTarget=modifier.heightIn(min=48.dp)
        .clickable(enabled=enabled,role=Role.Button,onClickLabel=action,onClick=onManage).padding(vertical=6.dp)
    val actionTint=if(enabled) colors.primary else colors.onSurface.copy(alpha=.38f)
    if(state=="Running") {
        Box(touchTarget,contentAlignment=Alignment.BottomEnd) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                HostReadyLabel()
                Text(action,style=SettingsType.detail.copy(fontWeight=FontWeight.SemiBold),color=actionTint)
            }
        }
        return
    }
    Column(touchTarget,verticalArrangement=Arrangement.spacedBy(2.dp,Alignment.CenterVertically),
        horizontalAlignment=Alignment.End) {
        if(state!="Off") Text(tailscaleStatusLabel(state),style=SettingsType.detail,
            color=colors.onSurfaceVariant,textAlign=TextAlign.End)
        Text(action,style=SettingsType.detail,color=actionTint,textAlign=TextAlign.End)
    }
}

@Composable internal fun HostReadyLabel() {
    val green=hostSuccessTint()
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
        HostSuccessCheck(green)
        Text("Ready",style=SettingsType.detail,color=green)
    }
}

@Composable private fun hostSuccessTint() =
    if(LocalTerminalPalette.current.dark) Color(0xff73cd87) else Color(0xff217638)

@Composable private fun HostSuccessCheck(tint: Color) {
    Box(Modifier.size(16.dp).border(1.dp,tint,CircleShape),contentAlignment=Alignment.Center) {
        ChromeSymbol(ChromeIcon.CHECK,Modifier.size(10.dp),tint)
    }
}

@Composable private fun HostFormError(title: String,detail: String?=null) {
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().semantics {liveRegion=LiveRegionMode.Polite},
        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top) {
        Box(Modifier.padding(top=2.dp).size(15.dp).border(1.dp,colors.error,CircleShape),
            contentAlignment=Alignment.Center) {
            Text("!",style=SettingsType.detail,color=colors.error,modifier=Modifier.clearAndSetSemantics {})
        }
        Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(title,style=SettingsType.section,color=colors.error)
            detail?.let {Text(it,style=SettingsType.detail,color=colors.onSurfaceVariant)}
        }
    }
}

@Composable private fun ServerUrlStatus(status: ServerUrlCheck,onRetry: ()->Unit,canRetry: Boolean) {
    val colors=MaterialTheme.colorScheme
    val green=hostSuccessTint()
    when(status) {
        ServerUrlCheck.Editing -> Text("HTTPS address or ssh://user@host",style=SettingsType.detail)
        ServerUrlCheck.SshHostKeyChanged -> HostFormError("SSH host key changed",
            "Verify the new fingerprint with your host before connecting.")
        is ServerUrlCheck.Error -> {
            HostFormError("Can’t reach host","${status.reason}. ${serverCheckAdvice(status.reason)}")
            if(canRetry) TextButton(onClick=onRetry) {Text("Retry check",style=SettingsType.section)}
        }
        else -> Row(Modifier.semantics {liveRegion=LiveRegionMode.Polite},
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            when(status) {
                ServerUrlCheck.Checking -> {
                    CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=1.5.dp,color=colors.onSurfaceVariant)
                    Text("Checking…",style=SettingsType.detail,color=colors.onSurfaceVariant)
                }
                is ServerUrlCheck.Reachable -> {
                    HostSuccessCheck(green)
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color=green)) {append("Reachable")}
                        if(status.version.isNotBlank()) withStyle(SpanStyle(color=colors.onSurfaceVariant)) {
                            append(" · Rex ${status.version}")
                        }
                    },style=SettingsType.detail)
                }
                ServerUrlCheck.VerifySshHost -> Text("Verify the SSH fingerprint when connecting",style=SettingsType.detail)
                ServerUrlCheck.LocalNetworkPermission -> Text("Local network access is needed to check this host",style=SettingsType.detail)
                else -> Unit
            }
        }
    }
}

private enum class ServerConfirmation(val label: String) { DISCONNECT("Disconnect"), REMOVE("Remove") }

@Composable private fun ServerConfirmationSheet(
    server: ServerProfile,action: ServerConfirmation,hazeState: HazeState?,error: String?,onCancel: ()->Unit,onConfirm: ()->Unit,
) {
    ConfirmationDrawer("${action.label} host?",
        if(action==ServerConfirmation.REMOVE) "Cancel removing host" else "Cancel disconnecting host",
        subject=server.label,message=when(action) {
            ServerConfirmation.DISCONNECT -> "Disconnect this phone from the host. Its sessions keep running."
            ServerConfirmation.REMOVE -> "Remove this host from the saved list on this phone."
        },confirmLabel=action.label,enabled=true,hazeState=hazeState,onCancel=onCancel,onConfirm=onConfirm,
        destructive=action==ServerConfirmation.REMOVE,nested=true,error=error)
}

@Composable private fun JumpHostPicker(hosts: List<ServerProfile>,selected: String?,onClose: ()->Unit,onAdd: ()->Unit,onSelect: (String?)->Unit) {
    var search by remember {mutableStateOf("")}
    val matching=hosts.filter {it.label.contains(search,true) || it.endpoint.contains(search,true)}
    AlertDialog(onDismissRequest=onClose,title={Text("Choose jump host",style=SettingsType.title)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick=onAdd,modifier=Modifier.fillMaxWidth()) {Text("Add jump host")}
            if(hosts.isNotEmpty()) OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),label={Text("Search saved SSH hosts")},singleLine=true)
            Column(Modifier.heightIn(max=280.dp).verticalScroll(rememberScrollState())) {
                if(hosts.isEmpty()) Text("No eligible saved SSH hosts.",style=SettingsType.detail)
                else if(matching.isEmpty()) Text("No matching SSH hosts.",style=SettingsType.detail)
                matching.forEach {host->
                    Surface(onClick={onSelect(host.endpoint)},shape=RoundedCornerShape(12.dp),color=if(host.endpoint==selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Text(host.label,style=SettingsType.row)
                            Text(host.endpoint,style=SettingsType.detail,maxLines=1,overflow=TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    },confirmButton={TextButton(onClick=onClose) {Text("Cancel")}},dismissButton={
        if(selected!=null) TextButton(onClick={onSelect(null)}) {Text("Use direct SSH")}
    })
}
