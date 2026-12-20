package dev.shulhi.rex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

internal data class SessionTreeActions(
    val refreshTabs: (SessionTarget)->Unit,
    val openTab: (SessionTarget,SessionTab)->Unit,
    val newTab: ((SessionTarget)->Unit)?=null,
    val newSession: ((ServerProfile)->Unit)?=null,
    val manageHosts: (()->Unit)?=null,
    val tabActions: (SidebarTabTarget)->List<SwitcherRowAction> = {emptyList()},
    val moveTab: ((SidebarTabTarget,String?)->Boolean)?=null,
    val renameSession: ((SessionTarget)->Unit)?=null,
    val closeSession: ((SessionTarget)->Unit)?=null,
)

internal fun sidebarTabKey(target: SessionTarget,tab: SessionTab)="tab:${target.key}:${tab.id}"

internal fun LazyListScope.sessionTree(
    groups: List<SessionGroup>,current: String,collapsed: List<String>,actions: SessionTreeActions,
    activity: Map<ServerProfile,Map<Pair<String,String>,SidebarTabActivity>>,animateWorking: Boolean,
    onlineHosts: Set<String>,revealedTab: String?,onTabReveal: (String,Boolean)->Unit,
    drag: TabDrag,tabPlacement: LazyItemScope.(String)->Modifier,canReorder: Boolean,
    menuFrost: Modifier,hostMenuWidth: Dp,hostOptions: String?,onHostOptions: (String?)->Unit,
    sessionRow: @Composable (SessionTarget)->Unit,currentTabs: LazyListScope.(List<SessionTab>?)->Unit,
) {
    groups.forEach {group->
        item(key="server:${group.server.id}") {
            Box(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(start=10.dp,end=4.dp,top=3.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    val ink=MaterialTheme.colorScheme.onSurfaceVariant
                    ServerGlyph(group.server.icon,Modifier.size(16.dp),ink)
                    Column(Modifier.weight(1f)) {
                        Text(group.server.label,style=SettingsType.section,fontWeight=FontWeight.Normal,
                            color=ink,maxLines=1,overflow=TextOverflow.Ellipsis)
                        if(group.sessions.isEmpty()) Text(if(group.server.id in onlineHosts) "No sessions" else "Offline",
                            style=sidebarLabelStyle,color=ink)
                    }
                    if(actions.newSession!=null || actions.manageHosts!=null) {
                        ChromeButton(ChromeIcon.MORE,"Options for ${group.server.label}",modifier=Modifier.size(32.dp)) {
                            onHostOptions(group.server.id)
                        }
                    }
                }
                if(hostOptions==group.server.id) Popup(
                    popupPositionProvider=rememberSidebarPopupPositioner(alignEnd=true,preferAbove=false),
                    onDismissRequest={onHostOptions(null)},properties=PopupProperties(focusable=true),
                ) {
                    Column(Modifier.width(hostMenuWidth).shadow(5.dp,sidebarMenuShape).then(menuFrost)
                        .testTag("Frosted host actions").padding(vertical=4.dp)) {
                        actions.newSession?.let {newSession->
                            TerminalMenuItem("New session",ChromeIcon.ADD,onClick={onHostOptions(null);newSession(group.server)})
                        }
                        actions.manageHosts?.let {manage->
                            TerminalMenuItem("Remote hosts",ChromeIcon.SERVER,onClick={onHostOptions(null);manage()})
                        }
                    }
                }
            }
        }
        group.sessions.forEach {target->
            item(key="session:${target.key}") {sessionRow(target)}
            if(target.key !in collapsed) {
                if(target.key==current) currentTabs(target.tabItems)
                else {
                    val original=target.tabItems
                    val tabs=original?.let {items->
                        if(items.any {sidebarTabKey(target,it)==drag.id}) {
                            val byKey=items.associateBy {sidebarTabKey(target,it)}
                            drag.order.mapNotNull(byKey::get)
                        } else items
                    }
                    if(tabs.isNullOrEmpty()) item(key="empty-tabs:${target.key}") {
                        if(tabs==null) TextButton(onClick={actions.refreshTabs(target)},modifier=Modifier.padding(start=16.dp)) {
                            Text("Load tabs",style=SettingsType.paneDetail)
                        }
                        else Text("No tabs yet",Modifier.padding(start=20.dp,top=6.dp,bottom=6.dp),
                            style=SettingsType.paneDetail,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else itemsIndexed(tabs,key={_,tab->sidebarTabKey(target,tab)}) {index,tab->
                        val status=activity[target.server]?.get(target.session.id to tab.id)
                        val key=sidebarTabKey(target,tab)
                        val destination=SidebarTabTarget(target,tab)
                        val move=actions.moveTab
                        val reorder=if(canReorder && move!=null) buildList {
                            val ids=original.orEmpty().map {it.id}
                            val i=ids.indexOf(tab.id)
                            fun moveBy(delta: Int): Boolean {
                                val to=i+delta
                                if(to !in ids.indices) return false
                                val order=ids.toMutableList().apply {removeAt(i);add(to,tab.id)}
                                return move(destination,order.getOrNull(to+1))
                            }
                            if(i>0) add(CustomAccessibilityAction("Move up") {moveBy(-1)})
                            if(i<ids.lastIndex) add(CustomAccessibilityAction("Move down") {moveBy(1)})
                        } else emptyList()
                        RemoteSessionTabRow(tab,index,tabs.size,status,animateWorking,
                            actions.tabActions(destination),reorder,revealedTab==key,tabPlacement(key),
                            {onTabReveal(key,it)}) {actions.openTab(target,tab)}
                    }
                }
            }
        }
    }
}

@Composable internal fun SessionExpandButton(target: SessionTarget,expanded: Boolean,onToggle: ()->Unit) {
    val name=target.session.label
    ChromeButton(ChromeIcon.CHEVRON,if(expanded) "Collapse tabs for $name" else "Expand tabs for $name",
        modifier=Modifier.size(32.dp).semantics {stateDescription=if(expanded) "Expanded" else "Collapsed"}
            .graphicsLayer {rotationZ=if(expanded) 90f else 0f},onClick=onToggle)
}

@Composable internal fun SessionAddButton(target: SessionTarget,enabled: Boolean,onAdd: ()->Unit) {
    val ink=MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha=if(enabled) 1f else .38f)
    Box(Modifier.size(32.dp).clip(CircleShape).clickable(enabled=enabled,role=Role.Button,onClick=onAdd)
        .semantics {contentDescription="New tab in ${target.session.label}"},contentAlignment=Alignment.Center) {
        Box(Modifier.size(18.dp).border(1.dp,ink,CircleShape),contentAlignment=Alignment.Center) {
            ChromeSymbol(ChromeIcon.ADD,Modifier.size(12.dp),ink)
        }
    }
}

internal fun sessionTabShape(index: Int,count: Int): RoundedCornerShape {
    val top=if(index==0) 12.dp else 0.dp
    val bottom=if(index==count-1) 12.dp else 0.dp
    return RoundedCornerShape(topStart=top,topEnd=top,bottomStart=bottom,bottomEnd=bottom)
}

@Composable internal fun SessionTabTitle(title: String,directory: String,color: Color,modifier: Modifier=Modifier) {
    val muted=MaterialTheme.colorScheme.onSurfaceVariant
    Text(buildAnnotatedString {
        append(title)
        if(directory.isNotBlank()) withStyle(SpanStyle(color=muted,fontSize=sidebarLabelStyle.fontSize)) {
            append("  ");append(directory)
        }
    },modifier,style=sidebarTabTitleStyle,color=color,maxLines=1,overflow=TextOverflow.Ellipsis)
}

@Composable internal fun SidebarTabIcon(id: String,programs: List<ProgramIdentity>,focus: Int,unread: Int,background: Color) {
    val primary=MaterialTheme.colorScheme.primary
    Box(Modifier.semantics {testTag="Tab program icon $id"},contentAlignment=Alignment.Center) {
        ProgramStack(programs.map {if(it.pending) ProgramIdentity.Terminal else it},focus,fixedSlot=true)
        if(unread>0) {
            val inset=(36.dp-programStackPaintedWidth(programs.size))/2
            Box(Modifier.align(Alignment.TopEnd).offset(x=4.dp-inset,y=(-2).dp).size(10.dp)
                .border(1.5.dp,background,CircleShape).background(primary,CircleShape)
                .semantics {testTag="Tab unread dot $id"})
        }
    }
}

@Composable private fun RemoteSessionTabRow(tab: SessionTab,index: Int,count: Int,status: SidebarTabActivity?,
    animateWorking: Boolean,actions: List<SwitcherRowAction>,reorder: List<CustomAccessibilityAction>,revealed: Boolean,
    modifier: Modifier,onReveal: (Boolean)->Unit,onClick: ()->Unit) {
    val scheme=MaterialTheme.colorScheme
    val title=tab.displayTitle(index+1)
    val unread=status?.unread ?: 0
    val busy=status?.working==true
    val progress=status?.progress
    val breathe=busy && animateWorking && progress?.percent==null
    val phase=rememberWorkingPhase(breathe)
    val indicator=terminalProgressColor(progress)
    val shape=sessionTabShape(index,count)
    SwitcherSwipeRow(revealed,onReveal,actions,enabled=actions.isNotEmpty(),
        modifier=modifier.padding(start=12.dp,end=6.dp),shape=shape,actionHeight=34.dp) {
        Column(Modifier.fillMaxWidth().background(scheme.surfaceVariant.copy(alpha=.42f))) {
            Row(Modifier.fillMaxWidth().clickable(enabled=tab.block.isNotBlank() || revealed,role=Role.Tab,
                onClick={if(revealed) onReveal(false) else onClick()})
                .heightIn(min=38.dp)
                .drawBehind {
                    if(busy) {
                        val bounds=tabMarkerBounds(size,layoutDirection,vertical=true,leading=expandedSidebarMarkerInset)
                        val brightness=if(breathe) workingBarBrightness(phase.value) else 1f
                        drawTabMarker(indicator,bounds.topLeft,bounds.size,progress?.percent,brightness,vertical=true)
                    }
                }
                .semantics {
                    contentDescription="Tab $title, ${tab.program.label}"+(progress?.let {", ${it.description}"} ?: if(busy) ", working" else "")
                    if(unread>0) stateDescription="$unread new activity items"
                    customActions=reorder+actions.filter {it.enabled}.map {action->CustomAccessibilityAction(action.label) {
                        onReveal(false);action.run();true
                    }}
                }
                .padding(start=sidebarTabIconInset,end=8.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                SidebarTabIcon(tab.id,listOf(tab.program),0,unread,scheme.surface)
                SessionTabTitle(title,tab.directory,scheme.onSurface,Modifier.weight(1f))
            }
            if(index<count-1) HorizontalDivider(Modifier.padding(start=48.dp,end=10.dp),thickness=.5.dp,
                color=scheme.outlineVariant.copy(alpha=.5f))
        }
    }
}
