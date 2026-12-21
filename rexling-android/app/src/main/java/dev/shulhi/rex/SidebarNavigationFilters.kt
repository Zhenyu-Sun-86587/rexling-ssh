package dev.shulhi.rex

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

internal val sidebarMenuShape=RoundedCornerShape(16.dp)

internal enum class SidebarHostFilter { ALL, ONLINE, CURRENT, CUSTOM }

@Stable internal class SidebarNavigationState(
    mode: SidebarHostFilter=SidebarHostFilter.ALL,hosts: List<String> = emptyList(),query: String="",
) {
    var mode by mutableStateOf(mode)
    var hosts by mutableStateOf(hosts)
    var query by mutableStateOf(query)
}

@Composable internal fun rememberSidebarNavigationState(): SidebarNavigationState = rememberSaveable(saver=listSaver(
    save={listOf(it.mode.name,it.query)+it.hosts},
    restore={SidebarNavigationState(SidebarHostFilter.valueOf(it[0]),it.drop(2),it[1])},
)) {SidebarNavigationState()}

@Composable internal fun SidebarNavigationFilters(
    query: String,onQuery: (String)->Unit,onSearchFocus: (Boolean)->Unit,
    hosts: List<ServerProfile>,shownHosts: List<String>,filter: SidebarHostFilter,
    menuFrost: Modifier,menuOpen: Boolean,onMenuOpen: (Boolean)->Unit,
    onFilter: (SidebarHostFilter)->Unit,onToggleHost: (String)->Unit,
) {
    val scheme=MaterialTheme.colorScheme
    val menuLabel=SettingsType.detail.copy(fontWeight=FontWeight.Normal)
    val focus=LocalFocusManager.current
    val positioner=rememberSidebarPopupPositioner()
    Row(Modifier.fillMaxWidth().padding(start=10.dp,end=8.dp,top=4.dp,bottom=2.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        Box {
            val filtered=filter!=SidebarHostFilter.ALL
            Box(Modifier.size(36.dp).clip(CircleShape)
                .clickable(role=Role.Button) {onMenuOpen(true)}
                .semantics {
                    contentDescription="Filter hosts"
                    stateDescription=when(filter) {
                        SidebarHostFilter.ALL->"All hosts"
                        SidebarHostFilter.ONLINE->"Online hosts, ${shownHosts.size} shown"
                        SidebarHostFilter.CURRENT->"Current host"
                        SidebarHostFilter.CUSTOM->"${shownHosts.size} hosts selected"
                    }
                },contentAlignment=Alignment.Center) {
                val ink=if(filtered) scheme.onPrimary else scheme.onSurfaceVariant
                Canvas(Modifier.size(22.dp)) {
                    val stroke=1.35.dp.toPx()
                    val radius=(size.minDimension-stroke)/2
                    if(filtered) drawCircle(scheme.primary,radius)
                    else drawCircle(ink,radius,style=Stroke(stroke))
                    fun line(y: Float,length: Float) {
                        val halfWidth=size.width*length/2
                        val centerY=size.height*y
                        drawLine(ink,Offset(center.x-halfWidth,centerY),Offset(center.x+halfWidth,centerY),
                            strokeWidth=stroke,cap=StrokeCap.Round)
                    }
                    line(.35f,.50f)
                    line(.50f,.33f)
                    line(.65f,.17f)
                }
            }
            if(menuOpen) Popup(popupPositionProvider=positioner,onDismissRequest={onMenuOpen(false)},
                properties=PopupProperties(focusable=true)) {
                Column(Modifier.width(200.dp).heightIn(max=280.dp).shadow(5.dp,sidebarMenuShape)
                    .then(menuFrost)
                    .testTag("Frosted host filter").verticalScroll(rememberScrollState()).padding(vertical=4.dp)) {
                    val padding=PaddingValues(horizontal=8.dp)
                    val leadingIcon=Modifier.offset(x=3.dp).size(18.dp)
                    fun choose(value: SidebarHostFilter) {
                        onFilter(value)
                        onMenuOpen(false)
                    }
                    DropdownMenuItem(text={Text("All hosts",style=menuLabel,maxLines=1,overflow=TextOverflow.Ellipsis)},
                        modifier=Modifier.height(42.dp),contentPadding=padding,onClick={choose(SidebarHostFilter.ALL)},
                        leadingIcon={ChromeSymbol(ChromeIcon.ALL_HOSTS,leadingIcon,scheme.onSurfaceVariant)},
                        trailingIcon={if(filter==SidebarHostFilter.ALL) ChromeSymbol(ChromeIcon.CHECK,Modifier.size(18.dp),scheme.primary)})
                    DropdownMenuItem(text={Text("Online hosts",style=menuLabel,maxLines=1,overflow=TextOverflow.Ellipsis)},
                        modifier=Modifier.height(42.dp),contentPadding=padding,onClick={choose(SidebarHostFilter.ONLINE)},
                        leadingIcon={ChromeSymbol(ChromeIcon.ONLINE_HOSTS,leadingIcon,scheme.onSurfaceVariant)},
                        trailingIcon={if(filter==SidebarHostFilter.ONLINE) ChromeSymbol(ChromeIcon.CHECK,Modifier.size(18.dp),scheme.primary)})
                    DropdownMenuItem(text={Text("Current host",style=menuLabel,maxLines=1,overflow=TextOverflow.Ellipsis)},
                        modifier=Modifier.height(42.dp),contentPadding=padding,onClick={choose(SidebarHostFilter.CURRENT)},
                        leadingIcon={ChromeSymbol(ChromeIcon.CURRENT_HOST,leadingIcon,scheme.onSurfaceVariant)},
                        trailingIcon={if(filter==SidebarHostFilter.CURRENT) ChromeSymbol(ChromeIcon.CHECK,Modifier.size(18.dp),scheme.primary)})
                    HorizontalDivider(Modifier.padding(horizontal=12.dp))
                    hosts.forEach {host->
                        DropdownMenuItem(text={Text(host.label,style=menuLabel,maxLines=1,overflow=TextOverflow.Ellipsis)},
                            modifier=Modifier.height(42.dp),contentPadding=padding,leadingIcon={ServerGlyph(host.icon,leadingIcon)},
                            trailingIcon={Checkbox(host.id in shownHosts,null,modifier=Modifier.size(20.dp))},
                            onClick={onToggleHost(host.id)})
                    }
                }
            }
        }
        SwitcherSearchField(query,onQuery,"Search",Modifier.weight(1f).onFocusChanged {onSearchFocus(it.isFocused)},
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
            keyboardActions=KeyboardActions(onDone={focus.clearFocus()})) {
            if(query.isNotEmpty()) ChromeButton(ChromeIcon.CLOSE,"Clear sidebar search",modifier=Modifier.size(22.dp)) {onQuery("")}
        }
    }
}

@Composable internal fun rememberSidebarPopupPositioner(alignEnd: Boolean=false,preferAbove: Boolean=true): PopupPositionProvider {
    val gap=with(LocalDensity.current) {6.dp.roundToPx()}
    return remember(gap,alignEnd,preferAbove) {SidebarPopupPositioner(gap,alignEnd,preferAbove)}
}

private class SidebarPopupPositioner(private val gap: Int,private val alignEnd: Boolean,private val preferAbove: Boolean):
    PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect,windowSize: IntSize,layoutDirection: LayoutDirection,
        popupContentSize: IntSize): IntOffset {
        val alignRight=alignEnd==(layoutDirection==LayoutDirection.Ltr)
        val start=if(alignRight) anchorBounds.right-popupContentSize.width else anchorBounds.left
        val above=anchorBounds.top-popupContentSize.height-gap
        val below=anchorBounds.bottom+gap
        val maxTop=(windowSize.height-popupContentSize.height-gap).coerceAtLeast(gap)
        val top=when {
            preferAbove && above>=gap->above
            below<=maxTop->below
            above>=gap->above
            anchorBounds.top>=windowSize.height-anchorBounds.bottom->gap
            else->maxTop
        }
        val horizontalMargin=if(alignEnd) 0 else gap
        val maxStart=(windowSize.width-popupContentSize.width-horizontalMargin).coerceAtLeast(horizontalMargin)
        return IntOffset(start.coerceIn(horizontalMargin,maxStart),top)
    }
}
