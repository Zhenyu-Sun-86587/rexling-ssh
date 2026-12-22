package dev.shulhi.rex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

@Composable internal fun QuickThemeMenuItem(dark: Boolean,onDark: (Boolean)->Unit) {
    TerminalMenuItem(if(dark) "Toggle Light theme" else "Toggle Dark theme",if(dark) ChromeIcon.SUN else ChromeIcon.MOON,onClick={onDark(!dark)})
}

private enum class AppearancePage(val title: String) {
    OVERVIEW("Appearance"), LIGHT_THEME("Light theme"), DARK_THEME("Dark theme"),
    GLASS("Overlay glass"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun AppearanceSheet(appearance: Appearance,themes: List<AppTheme>,light: AppTheme,dark: AppTheme,
    onAppearance: (Appearance)->Unit,onTheme: (String)->Unit,hazeState: HazeState?=null,
    glassEffects: Boolean=true,onGlassEffects: (Boolean)->Unit={},
    overlayGlassPresets: OverlayGlassPresets=OverlayGlassPresets(),
    onOverlayGlassPreset: (OverlayGlassTheme,NoticeGlassPreset)->Unit={_,_->},
    fontSizes: Map<TabWidthClass,Float> = emptyMap(),onFontSize: (TabWidthClass,Float)->Unit={_,_->},
    appZoomLevels: Map<TabWidthClass,Int> = emptyMap(),onAppZoom: (TabWidthClass,Int)->Unit={_,_->},
    currentWidth: TabWidthClass=currentTabWidth().first,
    onClose: ()->Unit) {
    var page by rememberSaveable {mutableStateOf(AppearancePage.OVERVIEW)}
    var sizeProfile by rememberSaveable(currentWidth) {mutableStateOf(currentWidth)}
    val overviewScroll=rememberScrollState()
    SettingsDrawer(page.title,"Close appearance",onClose,hazeState,
        onBack=if(page!=AppearancePage.OVERVIEW) ({page=AppearancePage.OVERVIEW}) else null) {
        val bodySize=if(LocalFullPageSettings.current) Modifier.weight(1f,fill=false) else Modifier.heightIn(max=600.dp)
        when(page) {
            AppearancePage.OVERVIEW -> Column(
                Modifier.fillMaxWidth().then(bodySize).verticalScroll(overviewScroll)
                    .padding(horizontal=16.dp).padding(top=8.dp,bottom=16.dp),
                verticalArrangement=Arrangement.spacedBy(16.dp),
            ) {
                SettingsSection("Theme") {
                    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),
                        verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Color mode",style=SettingsType.row)
                        PreferenceSegments(listOf(Appearance.SYSTEM,Appearance.LIGHT,Appearance.DARK),appearance,
                            {mode->when(mode) {
                                Appearance.SYSTEM->"System"
                                Appearance.LIGHT->"Light"
                                Appearance.DARK->"Dark"
                            }},showCheck=true,onSelect=onAppearance)
                    }
                    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.5f))
                    AppearanceThemeRow(AppearancePage.LIGHT_THEME.title,light) {page=AppearancePage.LIGHT_THEME}
                    SettingsDivider()
                    AppearanceThemeRow(AppearancePage.DARK_THEME.title,dark) {page=AppearancePage.DARK_THEME}
                }
                if(fontSizes.isNotEmpty()) {
                    AppearanceSizeSettings(currentWidth,sizeProfile,{sizeProfile=it},
                        fontSizes.getValue(sizeProfile),{onFontSize(sizeProfile,it)},
                        appZoomLevels[sizeProfile] ?: DefaultAppZoom,{onAppZoom(sizeProfile,it)})
                }
                SettingsSection("Glass") {
                    Row(Modifier.fillMaxWidth().toggleable(glassEffects,role=Role.Switch,onValueChange=onGlassEffects)
                        .padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text("Glass effects",style=SettingsType.row)
                            Text("Use refractive glass on drawers and floating controls.",style=SettingsType.detail,
                                color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked=glassEffects,onCheckedChange=null)
                    }
                    if(glassEffects) {
                        SettingsDivider()
                        val summary=if(overlayGlassPresets.light==overlayGlassPresets.dark)
                            "${overlayGlassPresets.light.label} in both modes"
                        else "${overlayGlassPresets.light.label} in light · ${overlayGlassPresets.dark.label} in dark"
                        SettingsRow("Overlay glass",summary,SettingsGlyph.APPEARANCE,{page=AppearancePage.GLASS})
                    }
                }
            }
            AppearancePage.LIGHT_THEME,AppearancePage.DARK_THEME -> {
                val isDark=page==AppearancePage.DARK_THEME
                val selected=if(isDark) dark else light
                val options=remember(themes,isDark) {themes.filter {it.terminal.dark==isDark}}
                ThemePicker(selected,options,bodySize,onTheme)
            }
            AppearancePage.GLASS -> Column(Modifier.fillMaxWidth().then(bodySize).verticalScroll(rememberScrollState())
                .padding(horizontal=16.dp).padding(top=8.dp,bottom=16.dp)) {
                OverlayGlassSettings(light,dark,overlayGlassPresets,onOverlayGlassPreset)
            }
        }
    }
}

@Composable private fun AppearanceSizeSettings(
    current: TabWidthClass,profile: TabWidthClass,onProfile: (TabWidthClass)->Unit,
    fontSize: Float,onFontSize: (Float)->Unit,zoom: Int,onZoom: (Int)->Unit,
) {
    val detailInk=MaterialTheme.colorScheme.onSurfaceVariant
    val sizeLabel=fontSizeLabel(fontSize)
    SettingsSection("Size") {
        Column(Modifier.fillMaxWidth().testTag("Appearance size").padding(horizontal=16.dp,vertical=12.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("This window uses ${current.title}.",style=SettingsType.detail,color=detailInk)
            PreferenceSegments(TabWidthClass.entries,profile,{it.title},onSelect=onProfile)
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.5f))
        Column(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(top=4.dp,bottom=12.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Terminal font size",Modifier.weight(1f),style=SettingsType.row)
                SizeStepper(sizeLabel,"font size",fontSize>TerminalFontSizes.start,fontSize<TerminalFontSizes.endInclusive,
                    onDecrease={onFontSize(fontSize-TerminalFontSizeStep)},onIncrease={onFontSize(fontSize+TerminalFontSizeStep)})
            }
            Slider(value=fontSize,onValueChange={onFontSize((it/TerminalFontSizeStep).roundToInt()*TerminalFontSizeStep)},
                valueRange=TerminalFontSizes,steps=((TerminalFontSizes.endInclusive-TerminalFontSizes.start)/TerminalFontSizeStep).toInt()-1,
                modifier=Modifier.semantics {contentDescription="Font size"})
            TerminalSettingsPreview(LocalTerminalPalette.current,fontSize,Modifier.clearAndSetSemantics {
                contentDescription="Terminal preview at $sizeLabel"
            })
        }
        HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.5f))
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("App zoom",style=SettingsType.row)
                if(zoom!=DefaultAppZoom) {
                    TextButton(onClick={onZoom(DefaultAppZoom)},contentPadding=PaddingValues(0.dp)) {
                        Text("Reset",style=SettingsType.detail)
                    }
                }
            }
            SizeStepper("$zoom%","app zoom",zoom>AppZoomRange.first,zoom<AppZoomRange.last,
                onDecrease={onZoom(zoom-AppZoomStep)},onIncrease={onZoom(zoom+AppZoomStep)})
        }
    }
}

@Composable private fun SizeStepper(
    value: String,label: String,canDecrease: Boolean,canIncrease: Boolean,onDecrease: ()->Unit,onIncrease: ()->Unit,
) {
    Row(verticalAlignment=Alignment.CenterVertically) {
        IconButton(onClick=onDecrease,enabled=canDecrease,
            modifier=Modifier.semantics {contentDescription="Decrease $label"}) {Text("−",fontSize=24.sp)}
        Text(value,Modifier.widthIn(min=52.dp),fontFamily=MonoUi,style=SettingsType.row,textAlign=TextAlign.Center)
        IconButton(onClick=onIncrease,enabled=canIncrease,
            modifier=Modifier.semantics {contentDescription="Increase $label"}) {Text("+",fontSize=24.sp)}
    }
}

@Composable private fun AppearanceThemeRow(label: String,theme: AppTheme,onClick: ()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(role=Role.Button,onClick=onClick).padding(horizontal=16.dp,vertical=10.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        ThemeSwatch(theme)
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(label,style=SettingsType.row)
            Text(theme.name,style=SettingsType.detail,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ChromeSymbol(ChromeIcon.RIGHT,Modifier.size(16.dp),MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable private fun ThemePicker(selected: AppTheme,options: List<AppTheme>,modifier: Modifier,onTheme: (String)->Unit) {
    val colors=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().then(modifier)) {
        TerminalSettingsPreview(selected.terminal,12f,
            Modifier.padding(horizontal=16.dp,vertical=8.dp).clearAndSetSemantics {
                contentDescription="Terminal preview for ${selected.name}"
            })
        LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false),
            contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            items(options,key={it.id}) {theme->
                val active=theme.id==selected.id
                val shape=RoundedCornerShape(12.dp)
                Row(Modifier.fillMaxWidth().clip(shape)
                    .background(if(active) colors.primaryContainer else colors.surfaceVariant.copy(alpha=.45f))
                    .semantics(mergeDescendants=true) {contentDescription="Theme ${theme.name}"}
                    .selectable(active,role=Role.RadioButton,onClick={onTheme(theme.id)}).padding(12.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    ThemeSwatch(theme)
                    Text(theme.name,Modifier.weight(1f),style=if(active) SettingsType.section else SettingsType.row,
                        color=if(active) colors.onPrimaryContainer else colors.onSurface)
                    if(active) ChromeSymbol(ChromeIcon.CHECK,Modifier.size(18.dp),colors.onPrimaryContainer)
                }
            }
        }
    }
}

@Composable private fun OverlayGlassSettings(
    light: AppTheme,dark: AppTheme,presets: OverlayGlassPresets,onPreset: (OverlayGlassTheme,NoticeGlassPreset)->Unit,
) {
    var editing by rememberSaveable {mutableStateOf<OverlayGlassTheme?>(null)}
    val appDark=LocalTerminalPalette.current.dark
    val target=editing ?: if(appDark) OverlayGlassTheme.DARK else OverlayGlassTheme.LIGHT
    val previewDark=when(target) {
        OverlayGlassTheme.LIGHT -> false
        OverlayGlassTheme.DARK -> true
        OverlayGlassTheme.BOTH -> appDark
    }
    val previewPreset=presets.forAppearance(previewDark)
    val selected=previewPreset.takeUnless {target==OverlayGlassTheme.BOTH && presets.light!=presets.dark}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        SettingsSection("Apply to") {
            Box(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp)) {
                PreferenceSegments(OverlayGlassTheme.entries,target,{it.label}) {editing=it}
            }
        }
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(if(previewDark) "Dark preview" else "Light preview",Modifier.padding(start=4.dp),
                style=SettingsType.section,color=MaterialTheme.colorScheme.primary)
            RexThemeTransition(previewDark,if(previewDark) dark else light,LocalGlassEffects.current,previewPreset,
                modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {displayedDark->
                NoticeGlassPreview(if(displayedDark) "Dark" else "Light")
            }
        }
        SettingsSection("Preset") {
            Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)) {
                PreferenceSegments(NoticeGlassPreset.entries,selected,{it.label},showCheck=true) {onPreset(target,it)}
                if(selected==null) {
                    Text("Light uses ${presets.light.label} · Dark uses ${presets.dark.label}",style=SettingsType.detail,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable private fun NoticeGlassPreview(mode: String) {
    val haze=remember {HazeState()}
    TerminalSettingsPreview(LocalTerminalPalette.current,12f,
        modifier=Modifier.clearAndSetSemantics {contentDescription="$mode overlay glass preview with a connection notice and pane switch caption"},
        haze=haze) {
        CompositionLocalProvider(LocalLaunchLoadingPosition provides null,LocalLaunchCursorVisible provides false) {
            Column(Modifier.fillMaxWidth().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                ConnectionNotice(ConnectionFeedback(ConnectionNoticeKind.RECONNECTING),onRetry={},hazeState=haze)
                PaneSwitchCaption(haze,ProgramIdentity(ProgramKind.GIT,"Git"),"Review changes","~/Dev/rexling")
            }
        }
    }
}

@Composable private fun TerminalSettingsPreview(
    palette: TerminalPalette,fontSize: Float,modifier: Modifier=Modifier,haze: HazeState?=null,
    overlay: (@Composable BoxScope.()->Unit)?=null,
) {
    val colors=MaterialTheme.colorScheme
    val shape=RoundedCornerShape(12.dp)
    Box(modifier.fillMaxWidth().clip(shape).border(1.dp,colors.outlineVariant,shape),
        contentAlignment=Alignment.Center) {
        val backdrop=if(haze==null) Modifier else Modifier.captureHaze(haze)
        Column(Modifier.fillMaxWidth().then(backdrop).background(Color(palette.background)).padding(12.dp)) {
            val density=LocalUnzoomedDensity.current ?: LocalDensity.current
            CompositionLocalProvider(LocalDensity provides density) {
                val style=SettingsType.detail.copy(fontFamily=MonoUi,fontSize=fontSize.sp,lineHeight=(fontSize*1.35f).sp)
                Text("❯ git status --short",color=Color(palette.accent),style=style,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(" M app/Terminal.kt",color=Color(palette.ansi[3]),style=style,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(" A app/Appearance.kt",color=Color(palette.ansi[2]),style=style,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text("❯ ▋",color=Color(palette.foreground),style=style,maxLines=1)
                if(haze!=null) {
                    Text("  ~/Dev/rexling  ·  main",color=Color(palette.ansi[4]),style=style,maxLines=1,
                        overflow=TextOverflow.Ellipsis)
                    Text("  2 files changed",color=Color(palette.foreground),style=style,maxLines=1,
                        overflow=TextOverflow.Ellipsis)
                }
            }
        }
        overlay?.invoke(this)
    }
}

@Composable private fun ThemeSwatch(theme: AppTheme) {
    val palette=theme.terminal
    Column(Modifier.size(64.dp,42.dp).clip(RoundedCornerShape(9.dp)).background(Color(palette.background))
        .border(1.dp,Color(palette.foreground).copy(alpha=.15f),RoundedCornerShape(9.dp)).padding(7.dp),verticalArrangement=Arrangement.SpaceBetween) {
        Text("❯ Aa",fontFamily=MonoUi,style=SettingsType.detail,color=Color(palette.foreground))
        Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {for(i in listOf(1,2,3,4,5)) Box(Modifier.size(7.dp,3.dp).background(Color(palette.ansi[i]),RoundedCornerShape(1.dp)))}
    }
}

private fun fontSizeLabel(size: Float): String {
    val text=if(size==size.toInt().toFloat()) size.toInt().toString() else size.toString()
    return "$text sp"
}
