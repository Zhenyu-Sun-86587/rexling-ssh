package dev.shulhi.rex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

internal fun connectionTitle(phase: String,network: Boolean?): String? = when {
    phase=="local_network_permission" -> "Local network access"
    phase !in listOf("connecting","reconnecting","error") -> null
    network==false -> "Waiting for network"
    phase=="connecting" -> "Connecting…"
    phase=="reconnecting" -> "Reconnecting…"
    else -> "Connection interrupted"
}

@Composable internal fun ConnectionNotice(phase: String,network: Boolean?,onRetry: ()->Unit,modifier: Modifier=Modifier,
    serverName: String="",hazeState: dev.chrisbanes.haze.HazeState?=null) {
    val title=connectionTitle(phase,network) ?: return
    val permissionRequired=phase=="local_network_permission"
    val connecting=network!=false && (phase=="connecting" || phase=="reconnecting")
    val detail=if(permissionRequired) "Allow access to connect to this server."
        else listOfNotNull(serverName.takeIf {it.isNotBlank()},"Input paused".takeIf {phase=="reconnecting"}).joinToString(" · ")
    val scheme=MaterialTheme.colorScheme
    val ink=scheme.onPrimaryContainer
    TransferNoticeSurface(modifier.semantics {liveRegion=LiveRegionMode.Polite},hazeState,
        container=scheme.primaryContainer,ink=ink,title=null) {
        Row(Modifier.padding(start=12.dp,end=4.dp,top=4.dp,bottom=4.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(connecting) CircularProgressIndicator(Modifier.size(16.dp),color=ink,strokeWidth=1.75.dp)
            else ChromeSymbol(ChromeIcon.SERVER,Modifier.size(16.dp),ink)
            Column(Modifier.weight(1f,fill=false)) {
                Text(title,style=UploadPillText)
                if(detail.isNotEmpty()) Text(detail,style=SettingsType.paneDetail,color=ink.copy(alpha=.8f),
                    maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            TextButton(onClick=onRetry,enabled=permissionRequired || network!=false,
                colors=ButtonDefaults.textButtonColors(contentColor=ink),
                contentPadding=PaddingValues(horizontal=8.dp)) {
                Text(if(permissionRequired) "Allow access" else "Retry",style=SettingsType.section)
            }
        }
    }
}

@Composable internal fun OtherOwnerNotice(block: String,otherOwner: Boolean,ready: Boolean,dimensions: Pair<Int,Int>?,onTake: ()->Unit,modifier: Modifier=Modifier,hazeState: dev.chrisbanes.haze.HazeState?=null,onVisibleChange: (Boolean)->Unit={}) {
    var visible by remember(block) {mutableStateOf(false)}
    LaunchedEffect(block,otherOwner,ready) {visible=false;if(otherOwner && ready) {delay(350);visible=true}}
    val showing=visible && otherOwner && ready
    val notify by rememberUpdatedState(onVisibleChange)
    val localHaze=remember {dev.chrisbanes.haze.HazeState()}
    LaunchedEffect(showing) {notify(showing)}
    DisposableEffect(Unit) {onDispose {notify(false)}}
    if(showing) Row(modifier.paneFrost(hazeState ?: localHaze,RoundedCornerShape(18.dp),edge=false).padding(start=11.dp,end=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
        Text("Sized by another client"+(dimensions?.let {" · ${it.first}×${it.second}"} ?: ""),fontSize=10.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Take over",Modifier.clickable(onClick=onTake).padding(vertical=9.dp),fontSize=10.sp,fontWeight=FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)
    }
}
@Composable internal fun OwnershipMenuItem(controlled: Boolean,enabled: Boolean,onClick: ()->Unit) {
    TerminalMenuItem(if(controlled) "Release control" else "Take control",ChromeIcon.POINTER,enabled=enabled,onClick=onClick)
}
@Composable internal fun ReadyNotice(epoch: Long,controlled: Boolean,ready: Boolean,modifier: Modifier=Modifier,hazeState: dev.chrisbanes.haze.HazeState?=null,onVisibleChange: (Boolean)->Unit={}) {
    var shown by remember {mutableLongStateOf(0)};var visible by remember {mutableStateOf(false)}
    LaunchedEffect(epoch,controlled,ready) {
        if(epoch>shown && controlled && ready) {shown=epoch;visible=true;try {delay(1400)} finally {visible=false}}
    }
    val notify by rememberUpdatedState(onVisibleChange)
    val localHaze=remember {dev.chrisbanes.haze.HazeState()}
    LaunchedEffect(visible) {notify(visible)}
    DisposableEffect(Unit) {onDispose {notify(false)}}
    if(visible) Text("Ready to type",modifier.paneFrost(hazeState ?: localHaze,RoundedCornerShape(12.dp),tint=MaterialTheme.colorScheme.primaryContainer,edge=false).padding(horizontal=12.dp,vertical=5.dp),
        fontSize=10.sp,color=MaterialTheme.colorScheme.onPrimaryContainer)
}
