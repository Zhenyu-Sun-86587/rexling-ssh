package dev.shulhi.rex

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable internal fun ServersSheet(model: RexModel,hazeState: dev.chrisbanes.haze.HazeState?=null,onDismiss: ()->Unit) {
    var editing by remember {mutableStateOf<ServerProfile?>(null)}
    var editor by remember {mutableStateOf(false)}
    var tailscale by remember {mutableStateOf(false)}
    var suggestion by remember {mutableStateOf<TailscaleDevice?>(null)}
    var removalError by remember {mutableStateOf<String?>(null)}
    var revealedServer by remember {mutableStateOf<String?>(null)}
    var search by remember {mutableStateOf("")}
    val scroll=rememberLazyListState()
    val connectable=model.servers.count {it.canConnect}
    val subtitle="${model.connectedCount} of $connectable connected"+
        if(connectable>1) " · switching keeps others open" else ""
    val activity=model.activitySources.associateBy {it.server.id}
    fun edit(server: ServerProfile?) {revealedServer=null;editing=server;suggestion=null;editor=true}
    if(!editor && !tailscale) SettingsDrawer("Servers","Close servers",onDismiss,hazeState,subtitle=subtitle,headerActions={
        ChromeButton(ChromeIcon.ADD,"Add server") {edit(null)}
    }) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false).heightIn(max=560.dp),state=scroll,
            contentPadding=PaddingValues(start=16.dp,end=16.dp,top=8.dp,bottom=28.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            if(model.servers.isNotEmpty()) item {
                OutlinedTextField(search,{search=it;revealedServer=null},Modifier.fillMaxWidth(),label={Text("Search hosts")},singleLine=true)
            }
            val matching=model.servers.filter {it.label.contains(search,true) || it.endpoint.contains(search,true)}
            if(matching.isEmpty()) item {
                Text(if(model.servers.isEmpty()) "Add a Rex server to get started." else "No matching hosts.",
                    Modifier.padding(vertical=12.dp),style=SettingsType.paneDetail,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(matching,key={it.id}) {server->
                val source=activity[server.id]?.takeIf {it.connected}
                ServerDrawerRow(
                    server,model.serverStatuses[server.id] ?: ServerStatus(),server.id==model.activeServerId,
                    unread=source?.items?.any {it.notifiable && it.key !in source.seen}==true,
                    working=source?.items?.any {it.state==ActivityState.WORKING}==true,
                    revealed=revealedServer==server.id,onReveal={open->
                        if(open) revealedServer=server.id else if(revealedServer==server.id) revealedServer=null
                    },
                    onSelect={if(server.canConnect) {model.connectServer(server.id);onDismiss()} else edit(server)},
                    onEdit={edit(server)},
                    onDisconnect={model.disconnectServer(server.id)},
                    onRemove={removalError=model.forgetServer(server.id)},
                )
            }
            item {TextButton(onClick={tailscale=true}) {Text("Discover Tailscale devices")}}
        }
    }
    if(editor) SavedHostEditor(model,editing,suggestion,onClose={editor=false},onConnect=onDismiss)
    if(tailscale) TailscaleSheet(onDismiss={tailscale=false},onChoose={device->
        tailscale=false;edit(null);suggestion=device
    })
    removalError?.let {message->
        AlertDialog(onDismissRequest={removalError=null},title={Text("Could not remove server")},text={Text(message)},
            confirmButton={TextButton(onClick={removalError=null}) {Text("OK")}})
    }
}

@Composable internal fun ServerDrawerRow(
    server: ServerProfile,status: ServerStatus,selected: Boolean,unread: Boolean,working: Boolean,
    revealed: Boolean,onReveal: (Boolean)->Unit,
    onSelect: ()->Unit,onEdit: ()->Unit,onDisconnect: ()->Unit,onRemove: ()->Unit,
) {
    var confirmation by remember(server.id) {mutableStateOf<ServerConfirmation?>(null)}
    val actions=buildList {
        add(SwitcherRowAction("Edit server",ChromeIcon.EDIT,run=onEdit))
        if(status.maintained) add(SwitcherRowAction("Disconnect server",ChromeIcon.UNPLUG) {
            confirmation=ServerConfirmation.DISCONNECT
        })
        add(SwitcherRowAction("Remove server",ChromeIcon.CLOSE,destructive=true) {
            confirmation=ServerConfirmation.REMOVE
        })
    }
    val colors=MaterialTheme.colorScheme
    val connecting=status.phase in listOf("connecting","reconnecting")
    val failed=status.phase=="error"
    val inactive=!status.connected && !connecting && !failed
    val connection=when {
        server.needsSshSetup -> "Setup required"
        server.relayOnly -> "Jump host only"
        else -> when(status.phase) {
            "connected" -> "Connected"
            "connecting" -> "Connecting…"
            "reconnecting" -> "Reconnecting…"
            "paused" -> "Paused"
            "error" -> "Connection failed"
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
    SwitcherSwipeRow(revealed,onReveal,actions,enabled=true) {
        Row(Modifier.fillMaxWidth().heightIn(min=64.dp)
            .background(rowBackground)
            .selectable(selected,role=Role.RadioButton,onClick={if(revealed) onReveal(false) else onSelect()})
            .semantics {
                contentDescription="Server ${server.label}"
                stateDescription=accessibilityStatus
                customActions=actions.map {action->
                    CustomAccessibilityAction(action.label) {onReveal(false);action.run();true}
                }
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
                    Text(status.version.takeIf {status.connected && it.isNotBlank()} ?: connection,
                        Modifier.widthIn(max=118.dp),style=SettingsType.paneDetail,
                        color=if(failed) colors.error else colors.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
                Text(server.endpoint,style=SettingsType.paneDetail,fontFamily=MonoUi,color=colors.onSurfaceVariant,
                    maxLines=1,overflow=TextOverflow.Ellipsis)
                if(failed && status.error.isNotBlank()) {
                    Text(status.error,style=SettingsType.paneDetail,color=colors.error,maxLines=2,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
    confirmation?.let {action->
        ServerConfirmationDialog(server,action,onCancel={confirmation=null},onConfirm={
            confirmation=null
            when(action) {
                ServerConfirmation.DISCONNECT -> onDisconnect()
                ServerConfirmation.REMOVE -> onRemove()
            }
        })
    }
}

@Composable private fun ServerIconDot(color: Color,background: Color,modifier: Modifier) {
    Box(modifier.size(10.dp).border(1.5.dp,background,CircleShape).background(color,CircleShape))
}

@Composable internal fun HostsPanel(model: RexModel,onOpen: ()->Unit,modifier: Modifier=Modifier) {
    var editing by remember {mutableStateOf<ServerProfile?>(null)}
    var editor by remember {mutableStateOf(false)}
    var tailscale by remember {mutableStateOf(false)}
    var suggestion by remember {mutableStateOf<TailscaleDevice?>(null)}
    var forgetting by remember {mutableStateOf<ServerProfile?>(null)}
    var forgetError by remember {mutableStateOf<String?>(null)}
    fun edit(host: ServerProfile?) {editing=host;suggestion=null;editor=true}
    HostsContent(model.servers,model.serverStatuses,model.activeServerId,
        onAdd={edit(null)},onTailscale={tailscale=true},
        onSelect={host->if(!host.canConnect) edit(host) else {model.connectServer(host.id);onOpen()}},
        onEdit={edit(it)},onDisconnect={model.disconnectServer(it.id)},onForget={forgetError=null;forgetting=it},modifier=modifier)
    if(editor) SavedHostEditor(model,editing,suggestion,onClose={editor=false},onConnect=onOpen)
    if(tailscale) TailscaleSheet(onDismiss={tailscale=false},onChoose={device->
        tailscale=false;suggestion=device;editing=null;editor=true
    })
    forgetting?.let {host->AlertDialog(onDismissRequest={forgetting=null},title={Text("Forget ${host.label}?")},
        text={Text(forgetError ?: "Remove this saved host from this device. Keys in your SSH key library are kept.")},
        confirmButton={TextButton(onClick={forgetError=model.forgetServer(host.id);if(forgetError==null) forgetting=null}) {Text("Forget")}},
        dismissButton={TextButton(onClick={forgetting=null}) {Text("Cancel")}})}
}

@Composable internal fun HostsContent(
    servers: List<ServerProfile>,statuses: Map<String,ServerStatus>,activeId: String,
    onAdd: ()->Unit,onTailscale: ()->Unit,onSelect: (ServerProfile)->Unit,
    onEdit: (ServerProfile)->Unit,onDisconnect: (ServerProfile)->Unit,onForget: (ServerProfile)->Unit,
    modifier: Modifier=Modifier,
) {
    val scheme=MaterialTheme.colorScheme
    var search by remember {mutableStateOf("")}
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Your hosts",style=MaterialTheme.typography.headlineLarge,fontWeight=FontWeight.Bold)
                Text("${servers.size} saved · ${statuses.values.count {it.connected}} connected",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick=onAdd) {Text("+ Add host")}
        }
        if(servers.isEmpty()) {
            Text("Your workspace starts here",style=MaterialTheme.typography.titleLarge)
            Text("Connect to Rex over SSH or HTTPS on your phone’s network or with built-in Tailscale.",style=MaterialTheme.typography.bodyMedium,color=scheme.onSurfaceVariant)
            HostEntryCard("Rex server","Enter an SSH or HTTPS URL. Save first, or connect now.","Add server",onAdd,true)
            HostEntryCard("Tailscale devices","Find a device on your tailnet and set it up in the same server editor.","Discover devices",onTailscale,false)
        } else {
            OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),label={Text("Search hosts")},singleLine=true)
            val matching=servers.filter {search.isBlank() || it.label.contains(search,true) || it.endpoint.contains(search,true)}
            for((heading,group) in listOf(
                "Rex hosts" to matching.filter {it.canConnect},
                "SSH jump hosts" to matching.filter {it.relayOnly && !it.needsSshSetup},
                "Old SSH hosts · setup required" to matching.filter {it.needsSshSetup},
            )) {
                if(group.isNotEmpty()) {
                    Text(heading,style=MaterialTheme.typography.labelLarge,color=scheme.onSurfaceVariant)
                    group.forEach {host->HostRow(host,statuses[host.id] ?: ServerStatus(),host.id==activeId,onSelect,onEdit,onDisconnect,onForget)}
                }
            }
            if(matching.isEmpty()) Text("No matching hosts.",style=MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick=onTailscale,modifier=Modifier.fillMaxWidth()) {Text("Discover Tailscale devices")}
        }
    }
}

@Composable private fun SavedHostEditor(
    model: RexModel,server: ServerProfile?,suggestion: TailscaleDevice?,onClose: ()->Unit,onConnect: ()->Unit,
) {
    val id=server?.id
    ServerEditor(server,onClose,status=model.serverStatuses[id] ?: ServerStatus(),suggestion=suggestion,hosts=model.servers,
        onRemove=server?.let {profile->{model.forgetServer(profile.id)}},
        onSaveOnly={label,url,icon,relayOnly->model.saveServer(id,label,url,icon,connect=false,relayOnly=relayOnly)},
        onSave={label,url,icon,_->model.saveServer(id,label,url,icon).also {if(it==null) onConnect()}})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ServerEditor(
    server: ServerProfile?,onClose: ()->Unit,status: ServerStatus=ServerStatus(),
    suggestion: TailscaleDevice?=null,hosts: List<ServerProfile> = emptyList(),onRemove: (() -> String?)?=null,
    onSaveOnly: ((String,String,ServerIcon,Boolean)->String?)?=null,onSave: (String,String,ServerIcon,Boolean)->String?,
) {
    val networkStatus by NetworkSettings.status.collectAsState()
    val tailnetConnected=networkStatus.optJSONObject("tailscale")?.optString("BackendState")=="Running"
    val savedRoute=remember(server?.endpoint) {NetworkSettings.route(server?.endpoint.orEmpty())}
    val savedKey=remember(server?.endpoint) {NetworkSettings.selectedKey(server?.endpoint.orEmpty())}
    val savedJump=remember(server?.endpoint) {server?.let {NetworkSettings.jumpEndpoint(it.endpoint)}}
    var name by remember(server?.id,suggestion?.id) {mutableStateOf(server?.label ?: suggestion?.label.orEmpty())}
    var endpoint by remember(server?.id,suggestion?.id) {mutableStateOf(server?.endpoint ?: suggestion?.let {
        java.net.URI("ssh","",it.address,-1,null,null,null).toASCIIString()
    }.orEmpty())}
    var icon by remember(server?.id) {mutableStateOf(server?.icon ?: ServerIcon.GLOBE)}
    var error by remember {mutableStateOf<String?>(null)}
    var route by remember(server?.id) {mutableStateOf(savedRoute)}
    var selectedKey by remember(server?.id) {mutableStateOf(savedKey)}
    var relayOnly by remember(server?.id) {mutableStateOf(server?.relayOnly==true)}
    var jump by remember(server?.id) {mutableStateOf(savedJump)}
    var jumpOpen by remember {mutableStateOf(false)}
    var routesOpen by remember {mutableStateOf(false)}
    var networkOpen by remember {mutableStateOf(false)}
    var confirmRemove by remember {mutableStateOf(false)}
    var removalError by remember {mutableStateOf<String?>(null)}
    var busy by remember {mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    val scroll=rememberScrollState()
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(10.dp)
    val normalized=remember(endpoint) {runCatching {ServerProfile.normalizeEndpoint(endpoint)}.getOrNull()}
    val ssh=normalized?.startsWith("ssh://")==true
    val jumpOnly=ssh && relayOnly
    val chosenJump=jump.takeIf {ssh && !jumpOnly}
    val usedAsJump=server?.let {NetworkSettings.isUsedAsJump(it.endpoint)}==true
    val checkRoute=chosenJump?.let(NetworkSettings::route) ?: route
    val reachable=!jumpOnly && status.connected && normalized!=null && normalized==server?.endpoint &&
        chosenJump==savedJump && (chosenJump!=null || route==savedRoute) && (!ssh || selectedKey==savedKey)

    val checkAllowed=normalized!=null && !busy && !networkOpen && !jumpOnly && server?.needsSshSetup!=true
    val checkingKey=selectedKey.takeIf {ssh}
    var urlCheck by remember(normalized,checkRoute,checkingKey,chosenJump,checkAllowed,tailnetConnected) {
        mutableStateOf<ServerUrlCheck>(ServerUrlCheck.Editing)
    }
    LaunchedEffect(normalized,checkRoute,checkingKey,chosenJump,checkAllowed,tailnetConnected,reachable) {
        if(normalized==null || !checkAllowed || reachable) return@LaunchedEffect
        urlCheck=ServerUrlCheck.Editing
        delay(700)
        if(checkRoute==ServerNetworkRoute.BUILTIN && !tailnetConnected) {
            urlCheck=ServerUrlCheck.Error("Connect to built-in Tailscale first")
        } else {
            urlCheck=ServerUrlCheck.Checking
            urlCheck=NetworkSettings.checkServer(normalized,checkRoute,checkingKey,chosenJump)
        }
    }
    val urlState=if(reachable) ServerUrlCheck.Reachable(status.version) else urlCheck

    fun save(action: (String,String,ServerIcon,Boolean)->String?) {
        if(busy) return
        val profile=runCatching {ServerProfile.create(name,endpoint,icon=icon)}.getOrElse {error=it.message;return}
        if(hosts.any {it.id!=server?.id && it.endpoint==profile.endpoint && !it.needsSshSetup}) {error="That server is already saved";return}
        if(usedAsJump && server?.endpoint!=profile.endpoint) {error="Remove this jump host from its targets before changing its URL";return}
        if(jumpOnly && !java.net.URI(profile.endpoint).path.isNullOrEmpty()) {error="A jump-only host needs ssh://user@host without a Rex socket path";return}
        if(chosenJump!=null && hosts.none {it.endpoint==chosenJump && !it.needsSshSetup}) {error="Choose a saved SSH host before saving";return}
        val requestedRoute=route
        val requestedKey=selectedKey.takeIf {ssh}
        busy=true
        error=null
        scope.launch {
            val previousRoute=NetworkSettings.route(profile.endpoint)
            val previousKey=NetworkSettings.selectedKey(profile.endpoint)
            val previousJump=NetworkSettings.jumpEndpoint(profile.endpoint)
            var committed=false
            withContext(NonCancellable) {
                try {
                    error=NetworkSettings.saveHost(profile.endpoint,requestedRoute,requestedKey,chosenJump) ?:
                        action(profile.label,profile.endpoint,profile.icon,jumpOnly)
                    committed=error==null
                } catch(failure: Exception) {
                    error=failure.message ?: "Could not save server"
                } finally {
                    if(!committed) NetworkSettings.saveHost(profile.endpoint,previousRoute,previousKey,previousJump)
                    busy=false
                }
            }
            if(committed) onClose()
        }
    }

    if(networkOpen) {
        NetworkSheet(onClose={networkOpen=false})
        return
    }

    SettingsDrawer(if(server==null) "Add server" else "Edit server","Close server editor",onClose,
        onBack=onClose.takeIf {server!=null},backDescription="Back to servers",surfaceColor=colors.surface,
        showClose=server==null,dismissEnabled=!busy,headerActions={
            val canSave=endpoint.isNotBlank() && !busy
            if(!jumpOnly && onSaveOnly!=null) TextButton(onClick={save(onSaveOnly)},enabled=canSave,
                contentPadding=PaddingValues(horizontal=8.dp,vertical=6.dp)) {Text("Save only",style=SettingsType.row)}
            Button(onClick={save(if(jumpOnly) onSaveOnly ?: onSave else onSave)},enabled=canSave,modifier=Modifier.padding(end=8.dp),
                contentPadding=PaddingValues(horizontal=16.dp,vertical=6.dp)) {
                Text(when {
                    busy -> "Saving…"
                    jumpOnly -> "Save only"
                    server==null || onSaveOnly!=null -> "Save & connect"
                    else -> "Save"
                },style=SettingsType.row)
            }
        }) {
        HorizontalDivider(color=colors.outlineVariant.copy(alpha=.55f))
        Column(Modifier.fillMaxWidth().weight(1f,fill=false).heightIn(max=560.dp).verticalScroll(scroll)
            .padding(horizontal=16.dp).padding(top=12.dp,bottom=if(server==null) 28.dp else 12.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                ServerIconPicker(icon,compact=true,enabled=!busy) {icon=it}
                OutlinedTextField(name,{name=it;error=null},Modifier.weight(1f),label={Text("Name")},singleLine=true,
                    enabled=!busy,textStyle=SettingsType.body,shape=shape)
            }
            OutlinedTextField(endpoint,{endpoint=it;error=null},Modifier.fillMaxWidth(),label={Text("Server URL")},singleLine=true,
                enabled=!busy,isError=urlState is ServerUrlCheck.Error,textStyle=SettingsType.body.copy(fontFamily=MonoUi),shape=shape,
                keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri,imeAction=ImeAction.Done),
                placeholder={Text("https://host.tailnet.ts.net",style=SettingsType.detail,fontFamily=MonoUi)},
                supportingText={when {
                    suggestion!=null && endpoint.startsWith("ssh://@") -> Text("Enter the remote username before @.",style=SettingsType.detail)
                    jumpOnly -> Text("Assign an SSH key for forwarding. The gateway can run without Rex.",style=SettingsType.detail)
                    else -> ServerUrlStatus(urlState)
                }})
            if(server?.needsSshSetup==true) Text("Set up this host again. Import a key and verify its fingerprint when connecting.",
                style=SettingsType.detail,color=colors.primary)
            if(ssh && onSaveOnly!=null) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("Jump host only",Modifier.weight(1f),style=SettingsType.row)
                    Switch(relayOnly,{relayOnly=it;error=null},enabled=!busy,modifier=Modifier.semantics {contentDescription="Jump host only"})
                }
                if(!jumpOnly && !usedAsJump) {
                    Text("SSH jump host",style=SettingsType.detail,color=colors.onSurfaceVariant)
                    val jumpName=hosts.firstOrNull {it.endpoint==chosenJump}?.label ?: chosenJump
                    OutlinedButton(onClick={jumpOpen=true},enabled=!busy,modifier=Modifier.fillMaxWidth()) {
                        Text(jumpName?.let {"Via $it"} ?: "Choose a saved SSH host")
                    }
                    if(chosenJump!=null) Text("The jump host supplies the network route. The target uses its own SSH key.",
                        style=SettingsType.detail,color=colors.onSurfaceVariant)
                } else if(usedAsJump) Text("Other hosts use this SSH login as a jump host.",style=SettingsType.detail,color=colors.onSurfaceVariant)
            }
            if(normalized!=null && chosenJump==null) {
                Column {
                    ExposedDropdownMenuBox(routesOpen,{if(!busy) routesOpen=it}) {
                        OutlinedTextField(route.label,{},Modifier.fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable,enabled=!busy),
                            readOnly=true,enabled=!busy,singleLine=true,shape=shape,textStyle=SettingsType.body,
                            label={Text("Connection network")},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(routesOpen)},
                            supportingText={Text(if(route==ServerNetworkRoute.BUILTIN)
                                "Use a tailnet IP or device name." else "Use this phone’s network and existing VPN.",style=SettingsType.detail)})
                        ExposedDropdownMenu(routesOpen,{routesOpen=false}) {
                            ServerNetworkRoute.entries.forEach {choice->
                                DropdownMenuItem(text={Text(choice.label,style=SettingsType.row)},
                                    onClick={route=choice;routesOpen=false;error=null})
                            }
                        }
                    }
                    if(route==ServerNetworkRoute.BUILTIN) TextButton(onClick={networkOpen=true},enabled=!busy,
                        modifier=Modifier.padding(start=6.dp)) {
                        Text(if(tailnetConnected) "Connected" else "Set up / sign in",style=SettingsType.detail)
                    }
                }
            }
            if(ssh) SshKeyEditor(selectedKey,enabled=!busy) {selectedKey=it;error=null}
            error?.let {Text(it,color=colors.error,style=SettingsType.detail)}
            if(onRemove!=null) {
                HorizontalDivider(color=colors.outlineVariant.copy(alpha=.55f))
                TextButton(onClick={removalError=null;confirmRemove=true},enabled=!busy,colors=ButtonDefaults.textButtonColors(contentColor=colors.error)) {
                    ChromeSymbol(ChromeIcon.DELETE,Modifier.size(18.dp),LocalContentColor.current)
                    Spacer(Modifier.width(8.dp))
                    Text("Remove server",style=SettingsType.row)
                }
            }
        }
    }
    if(confirmRemove && onRemove!=null && server!=null) {
        ServerConfirmationDialog(server,ServerConfirmation.REMOVE,onCancel={confirmRemove=false},
            onConfirm={removalError=onRemove();if(removalError==null) {confirmRemove=false;onClose()}},error=removalError)
    }
    if(jumpOpen && normalized!=null) JumpHostPicker(hosts.filter {
        it.id!=server?.id && !it.needsSshSetup && it.endpoint.startsWith("ssh://") && !sameSshHost(normalized,it.endpoint) && NetworkSettings.jumpEndpoint(it.endpoint)==null
    },chosenJump,onClose={jumpOpen=false},onSelect={jump=it;error=null;jumpOpen=false})
}

@Composable private fun ServerUrlStatus(status: ServerUrlCheck) {
    val colors=MaterialTheme.colorScheme
    val green=if(LocalTerminalPalette.current.dark) Color(0xff73cd87) else Color(0xff217638)
    when(status) {
        ServerUrlCheck.Editing -> Text("HTTPS address or ssh://user@host",style=SettingsType.detail)
        else -> Row(Modifier.padding(top=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            when(status) {
                ServerUrlCheck.Checking -> {
                    CircularProgressIndicator(Modifier.size(14.dp),strokeWidth=1.5.dp,color=colors.onSurfaceVariant)
                    Text("Checking…",style=SettingsType.detail,color=colors.onSurfaceVariant)
                }
                is ServerUrlCheck.Reachable -> {
                    Box(Modifier.size(16.dp).border(1.dp,green,CircleShape),contentAlignment=Alignment.Center) {
                        ChromeSymbol(ChromeIcon.CHECK,Modifier.size(10.dp),green)
                    }
                    Text(buildAnnotatedString {
                        withStyle(SpanStyle(color=green)) {append("Reachable")}
                        if(status.version.isNotBlank()) withStyle(SpanStyle(color=colors.onSurfaceVariant)) {
                            append(" · Rex ${status.version}")
                        }
                    },style=SettingsType.detail)
                }
                is ServerUrlCheck.Error -> {
                    Box(Modifier.size(14.dp).border(1.dp,colors.error,CircleShape),contentAlignment=Alignment.Center) {
                        Text("!",style=SettingsType.paneDetail,color=colors.error)
                    }
                    Text("Can’t reach server · ${status.reason}",style=SettingsType.detail,color=colors.error)
                }
                ServerUrlCheck.Editing -> Unit
            }
        }
    }
}

private enum class ServerConfirmation(val label: String) { DISCONNECT("Disconnect"), REMOVE("Remove") }

@Composable private fun ServerConfirmationDialog(
    server: ServerProfile,action: ServerConfirmation,onCancel: ()->Unit,onConfirm: ()->Unit,error: String?=null,
) {
    AlertDialog(onDismissRequest=onCancel,title={Text("${action.label} server?")},
        text={Text(error ?: when(action) {
            ServerConfirmation.DISCONNECT -> "Disconnect from “${server.label}” on this phone?"
            ServerConfirmation.REMOVE -> "Remove “${server.label}” from this phone?"
        })},
        confirmButton={TextButton(onClick=onConfirm) {
            Text(action.label,color=if(action==ServerConfirmation.REMOVE) MaterialTheme.colorScheme.error else LocalContentColor.current)
        }},
        dismissButton={TextButton(onClick=onCancel) {Text("Cancel")}})
}

@Composable private fun JumpHostPicker(hosts: List<ServerProfile>,selected: String?,onClose: ()->Unit,onSelect: (String?)->Unit) {
    var search by remember {mutableStateOf("")}
    val matching=hosts.filter {it.label.contains(search,true) || it.endpoint.contains(search,true)}
    AlertDialog(onDismissRequest=onClose,title={Text("Choose jump host",style=SettingsType.title)},text={
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(search,{search=it},Modifier.fillMaxWidth(),label={Text("Search saved SSH hosts")},singleLine=true)
            Column(Modifier.heightIn(max=280.dp).verticalScroll(rememberScrollState())) {
                if(hosts.isEmpty()) Text("Save a direct SSH host first. It doesn’t need Rex installed.",style=SettingsType.detail)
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

@Composable private fun HostEntryCard(title: String,description: String,action: String,onClick: ()->Unit,primary: Boolean) {
    val scheme=MaterialTheme.colorScheme
    Surface(shape=RoundedCornerShape(20.dp),color=if(primary) scheme.primaryContainer.copy(alpha=.35f) else scheme.surfaceContainer,
        border=BorderStroke(1.dp,if(primary) scheme.primary.copy(alpha=.45f) else scheme.outlineVariant)) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text(title,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.SemiBold)
            Text(description,style=MaterialTheme.typography.bodyMedium,color=scheme.onSurfaceVariant)
            if(primary) Button(onClick=onClick,modifier=Modifier.fillMaxWidth()) {Text(action)}
            else FilledTonalButton(onClick=onClick,modifier=Modifier.fillMaxWidth()) {Text(action)}
        }
    }
}

@Composable private fun HostRow(host: ServerProfile,status: ServerStatus,selected: Boolean,
    onSelect: (ServerProfile)->Unit,onEdit: (ServerProfile)->Unit,onDisconnect: (ServerProfile)->Unit,onForget: (ServerProfile)->Unit,
) {
    val scheme=MaterialTheme.colorScheme
    var menu by remember {mutableStateOf(false)}
    Surface(onClick={onSelect(host)},shape=RoundedCornerShape(18.dp),color=if(selected) scheme.primaryContainer.copy(alpha=.35f) else scheme.surfaceContainer,
        border=BorderStroke(1.dp,if(selected) scheme.primary.copy(alpha=.4f) else scheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(start=16.dp,top=14.dp,bottom=14.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            ServerGlyph(host.icon,Modifier.size(30.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text(host.label,style=MaterialTheme.typography.titleSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(host.endpoint,style=MaterialTheme.typography.bodySmall,maxLines=1,overflow=TextOverflow.Ellipsis,color=scheme.onSurfaceVariant)
                Text(if(host.needsSshSetup) "Setup required · tap to edit" else if(host.relayOnly) "Jump only · tap to edit" else when(status.phase) {
                    "connected"->if(selected) "Connected · viewing" else "Connected"
                    "connecting"->"Connecting…";"reconnecting"->"Reconnecting…";"paused"->"Paused"
                    "error"->"Connection failed · tap to retry";else->"Saved · tap to connect"
                },style=MaterialTheme.typography.labelSmall,color=if(status.connected) scheme.primary else scheme.onSurfaceVariant)
                if(status.error.isNotBlank()) Text(status.error,style=MaterialTheme.typography.bodySmall,maxLines=2,overflow=TextOverflow.Ellipsis,color=scheme.error)
            }
            Box {
                ChromeButton(ChromeIcon.MORE,"Host actions for ${host.label}") {menu=true}
                DropdownMenu(menu,{menu=false}) {
                    DropdownMenuItem(text={Text("Edit host")},onClick={menu=false;onEdit(host)})
                    if(host.canConnect && status.maintained) DropdownMenuItem(text={Text("Disconnect")},onClick={menu=false;onDisconnect(host)})
                    DropdownMenuItem(text={Text("Forget host")},onClick={menu=false;onForget(host)})
                }
            }
        }
    }
}
