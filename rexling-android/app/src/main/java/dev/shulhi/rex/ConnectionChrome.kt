package dev.shulhi.rex

import android.animation.ValueAnimator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private const val TopNoticeFrostOpacity = .68f
private val TopNoticeText=SettingsType.detail.copy(lineHeight=15.sp,letterSpacing=0.sp)

internal enum class ConnectionNoticeKind(val title: String) {
    CONNECTING("Connecting…"),
    RECONNECTING("Reconnecting…"),
    FAILED("Connection failed"),
    TAILSCALE_STARTING("Waiting for Tailscale…"),
    TAILSCALE_FAILED("Tailscale unavailable"),
    OFFLINE("Waiting for network"),
    PERMISSION("Local network access");

    val working get() = this == CONNECTING || this == RECONNECTING || this == TAILSCALE_STARTING
    val failed get() = this == FAILED || this == TAILSCALE_FAILED
}

internal data class ConnectionFeedback(val kind: ConnectionNoticeKind, val detail: String? = null)

internal fun connectionFeedback(
    phase: String, network: Boolean?, error: String = "", timedOut: Boolean = false,
    tailnet: BuiltInTailnetState? = null, retrying: Boolean = false,
): ConnectionFeedback? {
    if (phase == "local_network_permission") {
        return ConnectionFeedback(ConnectionNoticeKind.PERMISSION, "Allow local network access to connect.")
    }
    if (phase !in listOf("connecting", "reconnecting", "error")) return null
    if (network == false) {
        return ConnectionFeedback(ConnectionNoticeKind.OFFLINE, "Your phone is offline.")
    }
    if (retrying) {
        val kind = if (tailnet != null && tailnet != BuiltInTailnetState.READY) {
            ConnectionNoticeKind.TAILSCALE_STARTING
        } else ConnectionNoticeKind.RECONNECTING
        return ConnectionFeedback(kind)
    }
    val startupFailed = "waiting for built-in Tailscale to start" in error
    val tailnetDetail = when (tailnet) {
        BuiltInTailnetState.STARTING -> if (timedOut || startupFailed) "Built-in Tailscale didn’t become ready." else {
            return ConnectionFeedback(ConnectionNoticeKind.TAILSCALE_STARTING)
        }
        BuiltInTailnetState.CONTROL_UNREACHABLE -> "Tailscale control server unreachable."
        BuiltInTailnetState.SIGN_IN_REQUIRED -> "Sign in from Network settings."
        BuiltInTailnetState.STOPPED -> "Built-in Tailscale is off."
        else -> null
    }
    if (tailnetDetail != null) return ConnectionFeedback(ConnectionNoticeKind.TAILSCALE_FAILED, tailnetDetail)

    // A startup error belongs to the old tailnet stage once Tailscale is ready.
    val hostError = if (tailnet == BuiltInTailnetState.READY &&
        (startupFailed || "backend in state NoState" in error)
    ) "" else error
    if (phase == "error" || hostError.isNotBlank() || timedOut) {
        val detail = when {
            hostError.isNotBlank() -> serverCheckFailure(hostError).takeUnless { it == "Connection failed" }
                ?: "The host did not complete the connection."
            timedOut -> "The host took too long to respond."
            else -> null
        }
        return ConnectionFeedback(ConnectionNoticeKind.FAILED, detail)
    }
    return ConnectionFeedback(if (phase == "connecting") ConnectionNoticeKind.CONNECTING else ConnectionNoticeKind.RECONNECTING)
}

@Composable internal fun ConnectionNotice(feedback: ConnectionFeedback,onRetry: ()->Unit,
    modifier: Modifier=Modifier,hazeState: dev.chrisbanes.haze.HazeState?=null,host: ServerProfile?=null) {
    val kind=feedback.kind
    val permissionRequired=kind==ConnectionNoticeKind.PERMISSION
    val detail=feedback.detail ?: "Input paused".takeIf {kind==ConnectionNoticeKind.RECONNECTING}
    val scheme=MaterialTheme.colorScheme
    val failed=kind.failed
    val separateRetry=host==null && failed
    val floatingPill=host==null && !permissionRequired
    val darkPill=floatingPill && LocalTerminalPalette.current.dark
    val container=when {
        failed->scheme.errorContainer
        host!=null->scheme.surface
        else->scheme.primaryContainer
    }
    val ink=when {
        floatingPill->scheme.onSurface
        failed->scheme.onErrorContainer
        host!=null->scheme.onSurface
        else->scheme.onPrimaryContainer
    }
    val titleStyle=if(host==null) TopNoticeText.copy(fontWeight=FontWeight.SemiBold) else UploadPillText
    val detailStyle=if(host==null) TopNoticeText else SettingsType.paneDetail
    val accentInk=if(darkPill) lerp(scheme.primary,ink,.35f) else if(floatingPill) scheme.primary else ink
    val detailInk=ink.copy(alpha=if(darkPill) .94f else .8f)
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        val bubble=if(separateRetry) Modifier.weight(1f,fill=false) else Modifier
        val announce=bubble.semantics {liveRegion=LiveRegionMode.Polite}
        val notice: @Composable ()->Unit={
            val width=if(host==null) Modifier.width(IntrinsicSize.Max) else Modifier.width(260.dp)
            Column(
                width.padding(horizontal=if(floatingPill) 15.dp else 16.dp,vertical=if(floatingPill) 6.dp else 12.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp),
                horizontalAlignment=if(host==null) Alignment.Start else Alignment.CenterHorizontally,
            ) {
                if(host==null) {
                    val inputPaused=kind==ConnectionNoticeKind.RECONNECTING && feedback.detail==null
                    Row(horizontalArrangement=Arrangement.spacedBy(if(floatingPill) 9.dp else 8.dp),
                        verticalAlignment=if(inputPaused || detail==null) Alignment.CenterVertically else Alignment.Top) {
                        if(kind.working) ConnectionLoadingCursor(accentInk)
                        if(inputPaused) {
                            Text(buildAnnotatedString {
                                withStyle(SpanStyle(fontWeight=FontWeight.Bold)) {append(kind.title)}
                                withStyle(SpanStyle(fontWeight=FontWeight.Normal,color=detailInk)) {
                                    append(" · Input paused")
                                }
                            },Modifier.weight(1f,fill=false),style=titleStyle,maxLines=1,overflow=TextOverflow.Ellipsis)
                        } else Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                            Text(kind.title,style=titleStyle)
                            if(detail!=null) Text(detail,style=detailStyle,color=detailInk)
                        }
                    }
                } else {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        if(kind.working) ConnectionLoadingCursor(ink)
                        Text(kind.title,style=UploadPillText,textAlign=TextAlign.Center)
                    }
                    if(detail!=null) Text(detail,style=SettingsType.paneDetail,color=detailInk,
                        textAlign=TextAlign.Center,maxLines=1,overflow=TextOverflow.Ellipsis)
                    val hostInk=ink.copy(alpha=.68f)
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        ServerGlyph(host.icon,Modifier.size(13.dp),hostInk)
                        Text(host.label,style=SettingsType.paneDetail,color=hostInk,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
                if((failed && !separateRetry) || permissionRequired) {
                    OutlinedButton(
                        onClick=onRetry,modifier=Modifier.fillMaxWidth(),
                        border=BorderStroke(1.dp,ink.copy(alpha=.55f)),
                        colors=ButtonDefaults.outlinedButtonColors(contentColor=ink),
                    ) {
                        Text(if(permissionRequired) "Allow access" else "Retry",style=SettingsType.section)
                    }
                }
            }
        }
        if (floatingPill) {
            TopNoticePill(
                announce.widthIn(max=280.dp),hazeState,ink,
                tint=if(failed) scheme.error.copy(alpha=if(darkPill) .16f else .12f) else Color.Transparent,
                content=notice,
            )
        } else if (host==null) {
            TransferNoticeSurface(announce,hazeState,container=container,ink=ink,title=null,shape=NoticeCardShape,content=notice)
        } else Surface(announce.widthIn(max=280.dp),shape=NoticeCardShape,
            color=if(kind.working) Color.Transparent else container,contentColor=ink,content=notice)
        if (separateRetry) {
            TopNoticePill(
                Modifier.heightIn(min=28.dp).clickable(role=Role.Button,onClick=onRetry),
                hazeState,accentInk,outlined=true,
            ) {
                Text("Retry",Modifier.padding(horizontal=14.dp,vertical=6.dp),style=titleStyle,maxLines=1)
            }
        }
    }
}

@Composable
private fun TopNoticePill(
    modifier: Modifier, hazeState: dev.chrisbanes.haze.HazeState?, ink: Color,
    outlined: Boolean = false, tint: Color = Color.Transparent, content: @Composable () -> Unit,
) {
    val localHaze=remember {dev.chrisbanes.haze.HazeState()}
    Box(modifier,contentAlignment=Alignment.Center) {
        val outline=if(outlined) Modifier.border(.75.dp,ink.copy(alpha=.55f),CircleShape) else Modifier
        Box(Modifier.matchParentSize()
            .controlPillFrost(hazeState ?: localHaze,CircleShape,opacity=TopNoticeFrostOpacity,blur=24.dp)
            .background(tint,CircleShape)
            .then(outline))
        CompositionLocalProvider(LocalContentColor provides ink,content=content)
    }
}

@Composable internal fun ClosedTerminalNotice(
    tab: Boolean,
    hazeState: dev.chrisbanes.haze.HazeState,
    onUndo: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = TopNoticeText.copy(fontWeight = FontWeight.SemiBold)
    Row(modifier, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TopNoticePill(
            Modifier.weight(1f, fill = false).semantics { liveRegion = LiveRegionMode.Polite },
            hazeState, colors.onSurface,
        ) {
            Row(Modifier.padding(start = 11.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (tab) "Tab closed" else "Pane closed",
                    Modifier.weight(1f, fill = false), style = style,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDismiss)
                    .semantics { contentDescription = "Dismiss Undo" },
                    contentAlignment = Alignment.Center) {
                    ChromeSymbol(ChromeIcon.CLOSE, Modifier.size(14.dp), colors.onSurfaceVariant)
                }
            }
        }
        TopNoticePill(
            Modifier.heightIn(min = 32.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onUndo),
            hazeState, colors.primary, outlined = true,
        ) {
            Text("Undo", Modifier.padding(horizontal = 11.dp, vertical = 5.dp), style = style, maxLines = 1)
        }
    }
}

@Composable private fun ConnectionLoadingCursor(ink: Color) {
    LaunchLoadingSlot(ink) {
        if (!LocalLaunchCursorVisible.current) {
            BlinkingLoadingCursor(ink, Modifier.align(Alignment.Center))
        }
    }
}

@Composable private fun BlinkingLoadingCursor(color: Color, modifier: Modifier) {
    var lit by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        while (true) {
            delay(LoadingCursorBlinkMs)
            lit = !lit
        }
    }
    Canvas(modifier.size(width = 8.dp, height = 16.dp)) {
        if (lit) drawRoundRect(color, cornerRadius = CornerRadius(1.dp.toPx()))
    }
}

@Composable private fun LaunchLoadingSlot(
    color: Color,
    openingTerminal: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val reportPosition = LocalLaunchLoadingPosition.current
    Box(Modifier.size(16.dp).onGloballyPositioned { coordinates ->
        if (coordinates.isAttached && reportPosition != null) {
            val center = coordinates.localToScreen(Offset(coordinates.size.width / 2f, coordinates.size.height / 2f))
            if (center.x.isFinite() && center.y.isFinite()) {
                reportPosition(LaunchLoadingPosition(center, openingTerminal, color.toArgb()))
            }
        }
    }, content = content)
}

@Composable internal fun OpeningTerminalLabel(
    color: Color, modifier: Modifier = Modifier, mirrored: Boolean = false,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!mirrored && LocalLaunchCursorVisible.current) LaunchLoadingSlot(MaterialTheme.colorScheme.primary, openingTerminal = true)
        else Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            BlinkingLoadingCursor(MaterialTheme.colorScheme.primary, Modifier)
        }
        Text("Opening terminal…", fontFamily = if (mirrored) null else MonoUi,
            fontSize = if (mirrored) 11.sp else 12.sp, color = color)
    }
}

internal fun BoxScope.otherOwnerNoticePosition(headerOverlap: ()->Int,cornerClearance: Dp): Modifier =
    Modifier.align(Alignment.TopEnd)
        .offset {IntOffset(0,headerOverlap())}
        .padding(top=cornerClearance+6.dp,end=10.dp)

@Composable internal fun OtherOwnerNotice(block: String,otherOwner: Boolean,ready: Boolean,dimensions: Pair<Int,Int>?,onTake: ()->Unit,modifier: Modifier=Modifier,hazeState: dev.chrisbanes.haze.HazeState?=null,onVisibleChange: (Boolean)->Unit={}) {
    var visible by remember(block) {mutableStateOf(false)}
    LaunchedEffect(block,otherOwner,ready) {visible=false;if(otherOwner && ready) {delay(350);visible=true}}
    val showing=visible && otherOwner && ready
    val notify by rememberUpdatedState(onVisibleChange)
    LaunchedEffect(showing) {notify(showing)}
    DisposableEffect(Unit) {onDispose {notify(false)}}
    val colors=MaterialTheme.colorScheme
    if (showing) TopNoticePill(modifier,hazeState,colors.onSurface) {
        Row(
            Modifier.padding(start=15.dp,end=12.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(9.dp),
        ) {
            Text(
                "Sized by another client"+(dimensions?.let {" · ${it.first}×${it.second}"} ?: ""),
                Modifier.weight(1f, fill=false),
                style=TopNoticeText,maxLines=1,overflow=TextOverflow.Ellipsis,color=colors.onSurface,
            )
            Text(
                "Take over",Modifier.clickable(onClick=onTake).padding(vertical=6.dp),
                style=TopNoticeText,maxLines=1,fontWeight=FontWeight.SemiBold,color=colors.primary,
            )
        }
    }
}
@Composable internal fun OwnershipMenuItem(controlled: Boolean,enabled: Boolean,onClick: ()->Unit) {
    TerminalMenuItem(if(controlled) "Release control" else "Take control",ChromeIcon.POINTER,enabled=enabled,onClick=onClick)
}
