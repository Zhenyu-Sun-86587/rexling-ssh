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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import kotlin.math.roundToInt

@Composable internal fun QuickThemeMenuItem(dark: Boolean,onDark: (Boolean)->Unit) {
    TerminalMenuItem(if(dark) "Toggle Light theme" else "Toggle Dark theme",if(dark) ChromeIcon.SUN else ChromeIcon.MOON,onClick={onDark(!dark)})
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun AppearanceSheet(appearance: Appearance,themes: List<AppTheme>,light: AppTheme,dark: AppTheme,
    onAppearance: (Appearance)->Unit,onTheme: (String)->Unit,hazeState: dev.chrisbanes.haze.HazeState?=null,
    glassEffects: Boolean=true,onGlassEffects: (Boolean)->Unit={},
    overlayGlassPresets: OverlayGlassPresets=OverlayGlassPresets(),
    onOverlayGlassPreset: (OverlayGlassTheme,NoticeGlassPreset)->Unit={_,_->},
    onClose: ()->Unit) {
    var editing by rememberSaveable {mutableStateOf<Boolean?>(null)}
    SettingsDrawer(if(editing==null) "Appearance" else if(editing==true) "Dark theme" else "Light theme",
        "Close appearance",onClose,hazeState,onBack=if(editing!=null) ({editing=null}) else null) {
        val scroll=rememberScrollState()
        Column(Modifier.fillMaxWidth().heightIn(max=600.dp)
            .then(if(editing==null) Modifier.verticalScroll(scroll) else Modifier).padding(bottom=12.dp)) {
            if(editing==null) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Appearance.entries.forEach {mode->FilterChip(selected=appearance==mode,onClick={onAppearance(mode)},
                        label={Text(when(mode){Appearance.SYSTEM->"System";Appearance.DARK->"Dark";Appearance.LIGHT->"Light"})})}
                }
                for((label,preset) in listOf("Light theme" to light,"Dark theme" to dark)) {
                    Row(Modifier.fillMaxWidth().clickable {editing=preset.terminal.dark}.padding(horizontal=16.dp,vertical=12.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        ThemeSwatch(preset)
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(label,style=SettingsType.row)
                            Text(preset.name,style=SettingsType.detail,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ChromeSymbol(ChromeIcon.RIGHT,Modifier.size(16.dp),MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth().toggleable(glassEffects,role=Role.Switch,onValueChange=onGlassEffects)
                    .padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("Glass effects",style=SettingsType.row)
                        Text("Use refractive glass on drawers and controls.",style=SettingsType.detail,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked=glassEffects,onCheckedChange=null)
                }
                if(glassEffects) {
                    OverlayGlassSettings(light,dark,overlayGlassPresets,onOverlayGlassPreset)
                }
            } else {
                val selected=if(editing==true) dark else light
                val options=remember(themes,editing) {themes.filter {it.terminal.dark==editing}}
                TerminalSettingsPreview(selected.terminal,12f,
                    Modifier.padding(horizontal=16.dp,vertical=8.dp).clearAndSetSemantics {
                        contentDescription="Terminal preview for ${selected.name}"
                    })
                LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false),contentPadding=PaddingValues(horizontal=16.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    items(options,key={it.id}) {theme->
                        val active=theme.id==selected.id
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.45f))
                            .then(if(active) Modifier.border(1.dp,MaterialTheme.colorScheme.primary,RoundedCornerShape(12.dp)) else Modifier)
                            .semantics(mergeDescendants=true) {contentDescription="Theme ${theme.name}";this.selected=active;role=Role.RadioButton}
                            .clickable {onTheme(theme.id)}.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                            ThemeSwatch(theme)
                            Text(theme.name,Modifier.weight(1f),style=if(active) SettingsType.section else SettingsType.row)
                            if(active) ChromeSymbol(ChromeIcon.CHECK,Modifier.size(18.dp),MaterialTheme.colorScheme.primary)
                        }
                    }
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
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp).padding(top=4.dp),
        verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text("Overlay glass",style=SettingsType.section)
        PreferenceSegments(OverlayGlassTheme.entries,target,{it.label}) {editing=it}
        RexThemeTransition(previewDark,if(previewDark) dark else light,LocalGlassEffects.current,previewPreset,
            modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))) {displayedDark->
            NoticeGlassPreview(if(displayedDark) "Dark" else "Light")
        }
        PreferenceSegments(NoticeGlassPreset.entries,selected,{it.label},showCheck=true) {onPreset(target,it)}
        if(selected==null) {
            Text("Light uses ${presets.light.label} · Dark uses ${presets.dark.label}",style=SettingsType.detail,
                color=MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable internal fun FontSizeDialog(sizes: Map<TabWidthClass,Float>,current: TabWidthClass,
    onSize: (TabWidthClass,Float)->Unit,hazeState: dev.chrisbanes.haze.HazeState?=null,onClose: ()->Unit) {
    var editing by rememberSaveable {mutableStateOf<TabWidthClass?>(null)}
    val profile=editing ?: current
    val size=sizes.getValue(profile)
    val sizeLabel=if(size==size.toInt().toFloat()) "${size.toInt()} sp" else "$size sp"
    SettingsDrawer("Font size","Close font size",onClose,hazeState,subtitle="This window uses ${current.title}") {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(top=8.dp,bottom=12.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            PreferenceSegments(TabWidthClass.entries,profile,{it.title}) {editing=it}
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                IconButton(onClick={onSize(profile,size-TerminalFontSizeStep)},enabled=size>TerminalFontSizes.start,
                    modifier=Modifier.semantics {contentDescription="Decrease font size"}) {Text("−",fontSize=24.sp)}
                Text(sizeLabel,fontFamily=MonoUi,style=SettingsType.row)
                IconButton(onClick={onSize(profile,size+TerminalFontSizeStep)},enabled=size<TerminalFontSizes.endInclusive,
                    modifier=Modifier.semantics {contentDescription="Increase font size"}) {Text("+",fontSize=24.sp)}
            }
            Slider(value=size,onValueChange={onSize(profile,(it/TerminalFontSizeStep).roundToInt()*TerminalFontSizeStep)},
                valueRange=TerminalFontSizes,steps=((TerminalFontSizes.endInclusive-TerminalFontSizes.start)/TerminalFontSizeStep).toInt()-1,
                modifier=Modifier.semantics {contentDescription="Font size"})
            TerminalSettingsPreview(LocalTerminalPalette.current,size,Modifier.clearAndSetSemantics {
                contentDescription="Terminal preview at $sizeLabel"
            })
            TextButton(onClick=onClose,modifier=Modifier.align(Alignment.End)){Text("Done")}
        }
    }
}
