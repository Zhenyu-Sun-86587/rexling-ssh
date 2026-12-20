package dev.shulhi.rex

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal enum class TabBarPosition(val label: String) { BOTTOM("Bottom"), LEFT("Left"), RIGHT("Right") }
internal enum class TabRailStyle(val label: String) { ICONS("Icons"), TITLES("Icons and titles") }

internal fun tabRailWidth(style: TabRailStyle,windowWidthDp: Int=0)=when(style) {
    TabRailStyle.ICONS->52.dp
    TabRailStyle.TITLES->(windowWidthDp/4f).dp.coerceIn(172.dp,240.dp)
}

internal const val MinWideSidebarWidth=172
internal const val MaxWideSidebarWidth=380

@Composable internal fun SidebarSessionHeader(server: ServerProfile,session: String?,onClick: ()->Unit) {
    val scheme=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=8.dp)
        .clip(RoundedCornerShape(12.dp)).background(scheme.surfaceVariant.copy(alpha=.45f))
        .clickable(role=Role.Button,onClickLabel="Switch session",onClick=onClick)
        .padding(horizontal=12.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        ServerGlyph(server.icon,Modifier.size(18.dp),scheme.primary)
        Column(Modifier.weight(1f)) {
            Text(session ?: "Sessions",style=SettingsType.paneTitle,fontWeight=FontWeight.Normal,letterSpacing=0.sp,
                maxLines=1,overflow=TextOverflow.Ellipsis)
            if(server!=ServerProfile.Empty) Text(server.label,style=SettingsType.paneDetail,letterSpacing=0.sp,
                color=scheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        ChromeSymbol(ChromeIcon.SWITCH_SESSIONS,Modifier.size(18.dp),scheme.onSurfaceVariant)
    }
}

/** Where the tab bar sits, and how a side rail draws its tabs. Kept separately for folded and unfolded screens. */
internal data class TabBarLayout(val position: TabBarPosition=TabBarPosition.BOTTOM,val style: TabRailStyle=TabRailStyle.ICONS) {
    val side: Boolean get()=position!=TabBarPosition.BOTTOM
    fun encode()="${position.name},${style.name}"
    companion object {
        fun decode(raw: String?,default: TabBarLayout): TabBarLayout {
            val parts=raw?.split(',') ?: return default
            val position=TabBarPosition.entries.firstOrNull {it.name==parts.getOrNull(0)} ?: return default
            val style=TabRailStyle.entries.firstOrNull {it.name==parts.getOrNull(1)} ?: default.style
            return TabBarLayout(position,style)
        }
    }
}

/**
 * Which tab layout setting applies, by the app window's own width: the room the tabs actually have,
 * whether the window is a folded cover screen, the unfolded inner screen, or a split half of it.
 * On a Galaxy Z Fold: a portrait split half (~350dp) is narrow like a phone; the cover screen (~475dp)
 * and a landscape split half (~465dp) are medium; the inner screen held sideways (~933dp) is wide.
 */
internal enum class TabWidthClass(val title: String,val range: String,val key: String) {
    NARROW("Narrow","Under 440 dp","tab_layout_narrow"),
    MEDIUM("Medium","440–759 dp","tab_layout_medium"),
    WIDE("Wide","760 dp and up","tab_layout_wide");
    companion object {
        fun of(widthDp: Int): TabWidthClass = when {
            widthDp<440 -> NARROW
            widthDp<760 -> MEDIUM
            else -> WIDE
        }
    }
}

/** The current app window's width class, and its width in dp; both follow folding, rotation and split-screen resizes. */
@Composable internal fun currentTabWidth(): Pair<TabWidthClass,Int> {
    val width=LocalConfiguration.current.screenWidthDp
    return TabWidthClass.of(width) to width
}

/** Compact windows put the expanded rail over a visually receding, full-size workspace. */
@Composable internal fun SidebarWorkspace(side: TabBarPosition,open: Boolean,onClose: ()->Unit,
    drawer: @Composable (Dp)->Unit,content: @Composable ()->Unit) {
    val transition=updateTransition(open,label="Sidebar drawer")
    val progress=transition.animateFloat(transitionSpec={tween(260)},label="Sidebar reveal") {if(it) 1f else 0f}
    val visible=open || transition.currentState || transition.isRunning
    val backdrop=remember {HazeState()}
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    val atStart=side==TabBarPosition.LEFT
    val direction=if(atStart!=rtl) 1f else -1f
    val scheme=MaterialTheme.colorScheme
    BackHandler(enabled=open,onBack=onClose)
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(if(visible) scheme.surfaceVariant else scheme.background)) {
        Box(Modifier.fillMaxSize().then(if(visible) Modifier.hazeSource(backdrop) else Modifier).graphicsLayer {
            val amount=progress.value
            scaleX=1f-.075f*amount
            scaleY=scaleX
            translationX=direction*size.width*.11f*amount
            shape=RoundedCornerShape(24.dp*amount)
            clip=amount>0f
        }.then(if(open) Modifier.semantics {hideFromAccessibility()} else Modifier)) {content()}

        if(visible) {
            val interaction=remember {MutableInteractionSource()}
            Box(Modifier.matchParentSize().drawBehind {drawRect(scheme.scrim.copy(alpha=.30f*progress.value))}
                .clickable(interactionSource=interaction,indication=null,onClick=onClose)
                .semantics {contentDescription="Dismiss sidebar"})
            val width=(maxWidth*.68f).coerceAtMost(360.dp)
            val shape=if(atStart) RoundedCornerShape(topEnd=22.dp,bottomEnd=22.dp)
                else RoundedCornerShape(topStart=22.dp,bottomStart=22.dp)
            Box(Modifier.align(if(atStart) Alignment.CenterStart else Alignment.CenterEnd).width(width).fillMaxHeight()
                .graphicsLayer {translationX=-direction*size.width*(1f-progress.value)}
                .paneFrost(backdrop,shape,edge=false,opacity=.92f,blur=16.dp)
                .pointerInput(Unit) {awaitEachGesture {awaitFirstDown(requireUnconsumed=false)}}
                .windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Top+WindowInsetsSides.Bottom+
                        if(atStart) WindowInsetsSides.Start else WindowInsetsSides.End))
                .imePadding()) {
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {drawer(width)}
            }
        }
    }
}

internal data class TabRailSessions(val targets: List<SessionTarget>,val current: String,val onSelect: (String)->Unit,
    val actions: SessionTreeActions=SessionTreeActions({}, {_,_->}),
    val activity: Map<ServerProfile,Map<Pair<String,String>,SidebarTabActivity>> = emptyMap(),
    val hosts: List<ServerProfile> = targets.map {it.server}.distinctBy {it.id},
    val onlineHosts: Set<String> = targets.map {it.server.id}.toSet(),
    val currentHost: String?=targets.firstOrNull {it.key==current}?.server?.id,
    val hostSelection: SidebarHostSelection?=null)
internal val sidebarLabelStyle=TextStyle(fontSize=11.sp,lineHeight=14.sp,letterSpacing=0.sp,fontWeight=FontWeight.Normal)
internal val sidebarTabIconInset=10.5.dp
private const val sidebarTransitionMillis=180
@Composable private fun sidebarDensity(windowWidthDp: Int): Density {
    val density=LocalDensity.current
    val scale=if(TabWidthClass.of(windowWidthDp)==TabWidthClass.WIDE) 1.10f else 1.05f
    return remember(density,scale) {Density(density.density*scale,density.fontScale)}
}

/** A vertical tab list beside the terminal; [actions] (switcher, Activity, keyboard) sit at its foot. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun TerminalTabRail(windows: List<WindowItem>,selectedId: String,enabled: Boolean,
    onSelect: (String)->Unit,panePrograms: (WindowItem)->List<ProgramIdentity>,selectedPane: (WindowItem)->Int,
    side: TabBarPosition,style: TabRailStyle,paneTitle: (WindowItem,Int)->String={_,_->""},paneWorking: (WindowItem)->Boolean={false},
    onClose: (WindowItem)->Unit={},onMove: (String,String?)->Boolean={_,_->false},reorderKey: String="",
    paneProgress: (WindowItem)->TerminalProgress?={null},tabAttention: (WindowItem)->Int={0},animateWorking: Boolean=true,
    onStyle: (TabRailStyle)->Unit={},extendUnderNav: Boolean=false,onNewTab: (() -> Unit)?=null,
    windowWidthDp: Int=0,sessions: TabRailSessions?=null,headerOverlap: ()->Int={0},
    swipeBackdrop: PaneSwipeBackdrop?=null,hazeState: HazeState?=null,drawerWidth: Dp?=null,
    drawerHeader: (@Composable ()->Unit)?=null,wideWidth: Int?=null,onWideWidth: ((Int)->Unit)?=null,
    onSwitchWorkspace: (()->Unit)?=null,paneDirectory: (WindowItem,Int)->String={_,_->""},
    actions: @Composable ()->Unit) = CompositionLocalProvider(LocalDensity provides sidebarDensity(windowWidthDp)) {
    val titles=style==TabRailStyle.TITLES
    val hierarchy=sessions?.takeIf {titles && it.hosts.isNotEmpty()}
    var query by rememberSaveable {mutableStateOf("")}
    val hostSelection=sessions?.hostSelection ?: rememberSidebarHostSelection()
    val hostFilter=hostSelection.mode
    var searchFocused by remember {mutableStateOf(false)}
    var hostFilterMenuOpen by remember(hierarchy!=null) {mutableStateOf(false)}
    val filterHaze=remember {HazeState()}
    val captureFilterBackdrop=rememberBackdropCapture(hostFilterMenuOpen)
    val search=query.trim()
    val searching=search.isNotEmpty()
    val hostIds=hierarchy?.hosts.orEmpty().map {it.id}
    val shownHosts=when(hostFilter) {
        SidebarHostFilter.ALL->hostIds
        SidebarHostFilter.ONLINE->hostIds.filter {it in hierarchy?.onlineHosts.orEmpty()}
        SidebarHostFilter.CURRENT->hostIds.filter {it==hierarchy?.currentHost}
        SidebarHostFilter.CUSTOM->hostIds.filter {it in hostSelection.hosts}
    }
    val groups=hierarchy?.let {tree->
        val hosts=tree.hosts.filter {it.id in shownHosts}
        val targets=if(searching) tree.targets.map {target->
            if(target.key!=tree.current) target else target.copy(tabItems=windows.map {window->
                val pane=selectedPane(window)
                val block=window.blocks.getOrNull(pane)
                SessionTab(window.id,window.label,block?.id.orEmpty(),block?.label.orEmpty(),
                    panePrograms(window).getOrNull(pane) ?: ProgramIdentity.Loading,paneTitle(window,pane),paneDirectory(window,pane))
            })
        } else tree.targets
        remember(hosts,targets,tree.current,search) {SessionCatalog.sidebarGroups(hosts,targets,tree.current,search)}
    }.orEmpty()
    var collapsedSessions by rememberSaveable {mutableStateOf(emptyList<String>())}
    val sessionKeys=hierarchy?.targets.orEmpty().filter {it.server.id in shownHosts}.map {it.key}
    LaunchedEffect(sessionKeys,hierarchy?.current,searching) {
        if(hierarchy!=null) hierarchy.targets.forEach {target->
            if(target.server.id in shownHosts && target.key!=hierarchy.current &&
                (searching || target.key !in collapsedSessions)) hierarchy.actions.refreshTabs(target)
        }
    }
    val portrait=currentPaneOrientation()==PaneOrientation.PORTRAIT
    val tabsAtTop=hierarchy!=null && !portrait
    val wide=drawerWidth==null && TabWidthClass.of(windowWidthDp)==TabWidthClass.WIDE
    val allowResize=titles && wide && onWideWidth!=null
    val minWidth=MinWideSidebarWidth.dp
    val maxWidth=minOf(MaxWideSidebarWidth,windowWidthDp/2).coerceAtLeast(MinWideSidebarWidth).dp
    val preferredWidth=if(wide && wideWidth!=null) wideWidth.dp.coerceIn(minWidth,maxWidth)
        else tabRailWidth(TabRailStyle.TITLES,windowWidthDp)
    var dragWidth by remember(allowResize) {mutableStateOf<Dp?>(null)}
    val expandedFraction by animateFloatAsState(if(titles) 1f else 0f,tween(sidebarTransitionMillis),label="Tab rail width")
    val width=lerp(tabRailWidth(TabRailStyle.ICONS),dragWidth ?: preferredWidth,expandedFraction)
    val atStart=side==TabBarPosition.LEFT
    val atLeftEdge=atStart==(LocalLayoutDirection.current==LayoutDirection.Ltr)
    val tabAlignment=animateFloatAsState(if(tabsAtTop) 0f else 1f,
        spring(dampingRatio=.82f,stiffness=Spring.StiffnessMediumLow),label="Tab rail alignment")
    val tabSpacing=if(hierarchy==null) 4.dp else 0.dp
    // Keep the expanded hierarchy reachable from the bottom in portrait.
    val tabArrangement=remember(tabAlignment,tabSpacing) {
        Arrangement.spacedBy(tabSpacing,Alignment.Vertical {size,space->
            ((space-size)*tabAlignment.value).roundToInt()
        })
    }
    val scheme=MaterialTheme.colorScheme
    val divider=scheme.outlineVariant.copy(alpha=.65f)
    val list=rememberLazyListState()
    LaunchedEffect(search,shownHosts) {
        if(hierarchy!=null && (searching || hostFilter!=SidebarHostFilter.ALL)) list.scrollToItem(0)
    }
    var menuId by remember(reorderKey) {mutableStateOf<String?>(null)}
    val ids=windows.map {it.id}
    val index=ids.indexOf(selectedId)
    val markerWarp=rememberTabMarkerWarp(selectedId,reorderKey,vertical=true)
    val density=LocalDensity.current
    val direction=LocalLayoutDirection.current
    val selectedProgress=windows.getOrNull(index)?.let(paneProgress)
    val selectedColor=terminalProgressColor(selectedProgress)
    val leadingNewTab=onNewTab.takeUnless {hierarchy!=null}
    val leadingItems=if(leadingNewTab==null) 0 else 1
    val leadingClearance=if(leadingNewTab==null) 0 else with(density) {
        36.dp.roundToPx()+tabSpacing.roundToPx()
    }
    LaunchedEffect(ids) {menuId=null}
    LaunchedEffect(selectedId,reorderKey,index,leadingItems,leadingClearance,hierarchy?.current) {
        if(index>=0 && !searching) {
            if(hierarchy==null) list.animateScrollToItem(index+leadingItems,scrollOffset=-leadingClearance)
            else if(hierarchy.current !in collapsedSessions && groups.firstOrNull()?.sessions?.firstOrNull()?.key==hierarchy.current &&
                list.layoutInfo.visibleItemsInfo.none {it.key==selectedId}) {
                list.animateScrollToItem(index+2)
            }
        }
    }
    val glassVisible by remember(swipeBackdrop) {derivedStateOf {(swipeBackdrop?.reveal?.invoke() ?: 0f)>0f}}
    val glass=if(glassVisible && hazeState!=null) Modifier.paneFrost(hazeState,RectangleShape,edge=false,opacity=.55f) else Modifier
    Box(Modifier.zIndex(1f).fillMaxHeight().width(drawerWidth ?: width)) {
    Column(Modifier.fillMaxSize()
        .then(if(captureFilterBackdrop) Modifier.hazeSource(filterHaze) else Modifier)
        .onSizeChanged {swipeBackdrop?.railWidth=it.width}.then(glass)
        .drawWithContent {
            val opacity=1f-(swipeBackdrop?.reveal?.invoke() ?: 0f)
            if(drawerWidth==null) drawRect(scheme.surface.copy(alpha=opacity))
            drawContent()
            val stroke=.5.dp.toPx()
            val x=if(side==TabBarPosition.LEFT) size.width-stroke/2 else stroke/2
            if(drawerWidth==null) drawLine(divider,Offset(x,0f),Offset(x,size.height),strokeWidth=stroke)
        }
        // Reaches the screen edge under the gesture handle; its buttons stay above it.
        .then(if(extendUnderNav) Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)) else Modifier)
        .then(if(hierarchy!=null && drawerWidth==null) Modifier.layout {measurable,constraints->
            // Keep the expanded sidebar's scrollable lists below the compact header.
            val inset=headerOverlap().coerceIn(0,constraints.maxHeight)
            val content=measurable.measure(constraints.offset(vertical=-inset))
            layout(content.width,content.height+inset) {content.placeRelative(0,inset)}
        } else Modifier)
        .then(if(searchFocused && drawerWidth==null) Modifier.imePadding() else Modifier)
        .padding(vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        if(drawerWidth!=null) drawerHeader?.invoke()
        LazyColumn(Modifier.weight(1f).fillMaxWidth()
            .semantics {contentDescription=if(hierarchy!=null) "Sessions and tabs" else "Tabs"}
            .then(markerWarp.overlay(selectedId,selectedColor,selectedProgress?.percent)),state=list,
            contentPadding=PaddingValues(vertical=2.dp),
            verticalArrangement=tabArrangement) {
            val tabRows: LazyListScope.(List<SessionTab>?)->Unit={matchingTabs->
                // Lay out the add button with the tabs so their placement can animate together.
                if(leadingNewTab!=null) stickyHeader(key=0) {
                    val placement=Modifier.animateItem(fadeInSpec=null,fadeOutSpec=null)
                    Box(Modifier.fillMaxWidth().then(placement).background(scheme.surface),contentAlignment=Alignment.Center) {
                        ChromeButton(ChromeIcon.ADD,"New tab",enabled=enabled,onClick=leadingNewTab)
                    }
                }
                val visible=windows.withIndex().filter {(_,window)->matchingTabs==null || matchingTabs.any {it.id==window.id}}
                itemsIndexed(visible,key={_,item->item.value.id}) {row,item->
                    val (i,w)=item
                    fun moveBy(delta: Int): Boolean {
                        val target=i+delta
                        if(target !in windows.indices) return false
                        val reordered=ids.toMutableList().apply {removeAt(i);add(target,w.id)}
                        return onMove(w.id,reordered.getOrNull(target+1))
                    }
                    val active=w.id==selectedId
                    val programs=panePrograms(w)
                    val pane=selectedPane(w)
                    val program=programs.getOrNull(pane) ?: ProgramIdentity.Loading
                    val title=program.tabTitle(w.label,w.blocks.getOrNull(pane)?.label.orEmpty(),i+1,paneTitle(w,pane))
                    val unread=tabAttention(w)
                    val progress=paneProgress(w)
                    val busy=paneWorking(w) || progress?.busy==true
                    val indicator=terminalProgressColor(progress)
                    val showMarker=active || (hierarchy!=null && busy)
                    val breathe=showMarker && animateWorking && if(progress!=null) progress.busy && progress.percent==null else busy
                    val workPhase=rememberWorkingPhase(breathe)
                    val placement=Modifier.animateItem(fadeInSpec=null,fadeOutSpec=null)
                    DisposableEffect(markerWarp,w.id) {onDispose {markerWarp.forget(w.id)}}
                    val group=if(hierarchy!=null) Modifier.padding(start=12.dp,end=6.dp).clip(sessionTabShape(row,visible.size)) else Modifier
                    Box(placement.then(group)) {
                        Row(Modifier.fillMaxWidth().height(if(hierarchy!=null) 38.dp else if(titles) 44.dp else 48.dp)
                            .background(if(active) scheme.surfaceVariant else if(hierarchy!=null) scheme.surfaceVariant.copy(alpha=.42f) else Color.Transparent)
                            .then(markerWarp.item(w.id,density,direction))
                            .drawWithContent {
                                drawContent()
                                if(hierarchy!=null && row<visible.lastIndex) {
                                    val stroke=.5.dp.toPx()
                                    drawLine(divider,Offset(48.dp.toPx(),size.height-stroke/2),
                                        Offset(size.width-10.dp.toPx(),size.height-stroke/2),strokeWidth=stroke)
                                }
                                if(showMarker && (!active || markerWarp.stationary(selectedId))) {
                                    val bounds=tabMarkerBounds(size,layoutDirection,vertical=true)
                                    val brightness=if(breathe) workingBarBrightness(workPhase.value) else 1f
                                    drawTabMarker(indicator,bounds.topLeft,bounds.size,progress?.percent,brightness,vertical=true)
                                }
                            }
                            .semantics(mergeDescendants=true) {contentDescription="Tab $title, ${program.label}"+(progress?.let {", ${it.description}"} ?: if(busy) ", working" else "")}
                            .semantics {
                                selected=active
                                if(unread>0) stateDescription="$unread new activity items"
                                if(enabled) customActions=buildList {
                                    if(i>0) add(CustomAccessibilityAction("Move up") {moveBy(-1)})
                                    if(i<windows.lastIndex) add(CustomAccessibilityAction("Move down") {moveBy(1)})
                                }
                            }
                            .combinedClickable(enabled=enabled,role=Role.Tab,onLongClickLabel="Tab options",
                                onLongClick={menuId=w.id},onClick={onSelect(w.id)})
                            .padding(start=sidebarTabIconInset,end=if(titles) 8.dp else 0.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            SidebarTabIcon(w.id,programs,pane,unread,if(active) scheme.surfaceVariant else scheme.surface)
                            if(hierarchy!=null) {
                                SessionTabTitle(title,paneDirectory(w,pane),scheme.onSurface,Modifier.weight(1f))
                            } else if(titles) Text(title,Modifier.weight(1f),style=sidebarLabelStyle,
                                maxLines=2,overflow=TextOverflow.Ellipsis,color=if(active) scheme.onSurface else scheme.onSurfaceVariant)
                        }
                        DropdownMenu(menuId==w.id,{menuId=null},containerColor=scheme.surface,tonalElevation=0.dp) {
                            TerminalMenuItem("Move up",ChromeIcon.UP,enabled=enabled && i>0,onClick={menuId=null;moveBy(-1)})
                            TerminalMenuItem("Move down",ChromeIcon.DOWN,enabled=enabled && i<windows.lastIndex,onClick={menuId=null;moveBy(1)})
                            TerminalMenuItem("Close tab",ChromeIcon.CLOSE,enabled=enabled,onClick={menuId=null;onClose(w)})
                        }
                    }
                }
                if(hierarchy!=null && hierarchy.actions.newTab==null && onNewTab!=null) item(key=0) {
                    Box(Modifier.fillMaxWidth().animateItem(fadeInSpec=null,fadeOutSpec=null),
                        contentAlignment=Alignment.Center) {
                        ChromeButton(ChromeIcon.ADD,"New tab",enabled=enabled,onClick=onNewTab)
                    }
                }
            }
            if(hierarchy==null) tabRows(null) else {
                if(groups.isEmpty()) item {
                    Text(when {
                        searching->"No matches"
                        hostFilter==SidebarHostFilter.ONLINE->"No online hosts"
                        hostFilter==SidebarHostFilter.CURRENT->"No current host"
                        else->"No hosts selected"
                    },Modifier.padding(horizontal=14.dp,vertical=8.dp),
                        style=sidebarLabelStyle,color=scheme.onSurfaceVariant)
                }
                sessionTree(groups,hierarchy.current,if(searching) emptyList() else collapsedSessions,hierarchy.actions,
                    hierarchy.activity,animateWorking,hierarchy.onlineHosts,
                sessionRow={target->
                    val expanded=searching || target.key !in collapsedSessions
                    Row(Modifier.fillMaxWidth().padding(start=7.dp,end=3.dp)
                        .heightIn(min=34.dp),verticalAlignment=Alignment.CenterVertically) {
                        val active=target.key==hierarchy.current
                        Text(target.session.label,Modifier.weight(1f).semantics {selected=active}
                            .clickable(role=Role.Button,onClick={hierarchy.onSelect(target.key)})
                            .padding(start=10.dp,top=6.dp,bottom=6.dp),style=SettingsType.paneTitle,
                            color=if(active) scheme.primary else scheme.onSurface,
                            fontWeight=FontWeight.Normal,maxLines=1,overflow=TextOverflow.Ellipsis)
                        hierarchy.actions.newTab?.let {newTab->
                            SessionAddButton(target,enabled || !active) {newTab(target)}
                        }
                        if(!searching) SessionExpandButton(target,expanded) {
                            collapsedSessions=if(expanded) collapsedSessions+target.key else collapsedSessions-target.key
                            if(!expanded && target.key!=hierarchy.current) hierarchy.actions.refreshTabs(target)
                        }
                    }
                },currentTabs={tabs->tabRows(tabs.takeIf {searching})})
            }
        }
        if(hierarchy!=null) SidebarNavigationFilters(query,{query=it},{searchFocused=it},
            hierarchy.hosts,shownHosts,hostFilter,filterHaze,hostFilterMenuOpen,{hostFilterMenuOpen=it},
            onFilter={hostSelection.mode=it},onToggleHost={id->
                val next=if(id in shownHosts) shownHosts-id else shownHosts+id
                hostSelection.hosts=next
                hostSelection.mode=if(next.size==hostIds.size) SidebarHostFilter.ALL else SidebarHostFilter.CUSTOM
            })
        if(!(searchFocused && WindowInsets.ime.getBottom(density)>0)) {
            val switchButton: (@Composable ()->Unit)?=onSwitchWorkspace?.let {switch->
                {ChromeButton(ChromeIcon.LAST_WORKSPACE,"Switch to previous tab or session",enabled=enabled,onClick=switch)}
            }
            if(!titles) switchButton?.invoke()
            HorizontalDivider(Modifier.padding(horizontal=9.dp,vertical=4.dp),thickness=.5.dp,color=divider)
            val towardTerminal=if(atLeftEdge) -90f else 90f
            val toggleWidth=36.dp
            val toggleInset=(tabRailWidth(TabRailStyle.ICONS)-toggleWidth)/2
            val toggle: @Composable ()->Unit={
                ChromeButton(ChromeIcon.CHEVRON,if(drawerWidth!=null) "Close sidebar" else if(titles) "Show icons only" else "Show tab titles",
                    modifier=Modifier.size(toggleWidth)
                        .graphicsLayer {rotationZ=if(titles) -towardTerminal else towardTerminal}) {
                    onStyle(if(titles) TabRailStyle.ICONS else TabRailStyle.TITLES)
                }
            }
            if(!titles) Box(Modifier.padding(bottom=4.dp)) {actions()}
            val actionsInset=if(titles) 6.dp else 0.dp
            val inlineSwitch=titles && switchButton!=null &&
                (drawerWidth ?: width) >= toggleInset+actionsInset+toggleWidth+activityButtonDiameter+116.dp
            Column(Modifier.fillMaxWidth()
                .padding(start=if(atStart) toggleInset else actionsInset,end=if(atStart) actionsInset else toggleInset),
                horizontalAlignment=if(atStart) Alignment.Start else Alignment.End) {
                if(titles && !inlineSwitch) switchButton?.invoke()
                Row(Modifier.fillMaxWidth().height(activityButtonDiameter),
                    horizontalArrangement=if(atStart) Arrangement.Start else Arrangement.End,
                    verticalAlignment=Alignment.CenterVertically) {
                    if(atStart) toggle()
                    if(inlineSwitch && atStart) switchButton?.invoke()
                    if(titles) Box(Modifier.weight(1f),contentAlignment=if(atStart) Alignment.CenterEnd else Alignment.CenterStart) {
                        actions()
                    }
                    if(inlineSwitch && !atStart) switchButton?.invoke()
                    if(!atStart) toggle()
                }
            }
        }
    }
    if(allowResize) {
        val density=LocalDensity.current
        val resize=rememberDraggableState {delta->
            val adjustment=with(density) {delta.toDp()}*(if(atLeftEdge) 1f else -1f)
            dragWidth=((dragWidth ?: width)+adjustment).coerceIn(minWidth,maxWidth)
        }
        Box(Modifier.align(if(atStart) Alignment.CenterEnd else Alignment.CenterStart)
            .size(20.dp,72.dp).semantics {
                contentDescription="Resize sidebar"
                progressBarRangeInfo=ProgressBarRangeInfo((dragWidth ?: preferredWidth).value,minWidth.value..maxWidth.value)
                setProgress {
                    onWideWidth(it.coerceIn(minWidth.value,maxWidth.value).roundToInt())
                    true
                }
            }.draggable(resize,Orientation.Horizontal,
                onDragStarted={dragWidth=width},
                onDragStopped={dragWidth?.let {onWideWidth(it.value.roundToInt())};dragWidth=null}),
            contentAlignment=if(atStart) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(3.dp,34.dp).background(
                if(dragWidth!=null) scheme.primary else scheme.outline.copy(alpha=.65f),CircleShape))
        }
    }
    }

}
