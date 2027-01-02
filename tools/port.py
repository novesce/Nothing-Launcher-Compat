# SPDX-License-Identifier: GPL-3.0-only
"""Apply version-specific compatibility edits in a fresh, verified build tree."""
import re
import subprocess
import sys
from pathlib import Path
arm='--arm' in sys.argv
changes={}
sources={}
def edit(cls,find,replacement,n=1):
    cls=cls.replace('.','/')
    file,=Path('sm').glob('*/'+cls+'.smali')
    sources[cls]=file.parts[1]
    text = changes[cls] if cls in changes else file.read_text()
    if not hasattr(find,'sub'):
        if text.count(find) != n:
            raise ValueError(f'{cls}: expected {n} literal matches, found {text.count(find)} for {find!r}')
        text=text.replace(find,replacement)
    else:
        text,count=find.subn(replacement,text)
        if count != n:
            raise ValueError(f'{cls}: expected {n} regex matches, found {count} for {find!r}')
    changes[cls]=text
def method(cls,sig,body,locals=1):
    edit(cls,re.compile(r'(?ms)^(\.method [^\n]* '+re.escape(sig)+r')\n.*?^\.end method'),lambda m:m[1]+f'\n    .locals {locals}\n    '+body+'\n.end method')
def no(cls,sig):method(cls,sig,'return-void')
def zero(cls,sig):method(cls,sig,'const/4 v0, 0x0\n    return v0')
def null(cls,sig):method(cls,sig,'const/4 v0, 0x0\n    return-object v0')
# Vendor feature flags are unavailable on a generic phone.
zero('fe.a','a(Ljava/lang/String;)Z')
# The portable build omits the ARM64 Rive runtime.
if not arm:
    edit('com.nothing.launcher.NTLauncherApplication',re.compile(r'(?m)^    invoke-static [^\n]*Lapp/rive/runtime/kotlin/core/Rive;->init\$default.*$'),'')
# 5.0.11 has its own monochrome renderer. Persist the picker selection and
# the Home-only switch in this install, without editing the device theme.
# Keep the original normalization, cache listeners and main-thread delivery.
def icon_pref(cls, reader, setter, key, kind, default, uri):
    typ = {'String':'Ljava/lang/String;', 'Boolean':'Z'}[kind]
    getter = '-object' if kind == 'String' else ''
    prefs = f'''iget-object v0, p0, L{cls};->a:Landroid/content/Context;
    invoke-virtual {{v0}}, Landroid/content/Context;->createDeviceProtectedStorageContext()Landroid/content/Context;
    move-result-object v0
    const-string v1, "port_icon_theme"
    const/4 v2, 0x0
    invoke-virtual {{v0,v1,v2}}, Landroid/content/Context;->getSharedPreferences(Ljava/lang/String;I)Landroid/content/SharedPreferences;
    move-result-object v0
    const-string v1, "{key}"'''
    method(cls,reader,prefs+f'''
    {default}
    invoke-interface {{v0,v1,v2}}, Landroid/content/SharedPreferences;->get{kind}(Ljava/lang/String;{typ}){typ}
    move-result{getter} v0
    return{getter} v0''',3)
    # The original setters have already validated the caller and detected
    # real changes by this point. Dispatch on our own observer only.
    edit(cls,re.compile(r'(?m)^(\.method public final '+setter+r'\(Landroid/content/Context;[^\n]+\n)    \.registers \d+'),r'\1    .locals 3')
    edit(cls,re.compile(r'(?m)^    iget-object p0, p0, L'+cls+r';->\w:Landroid/content/ContentResolver;\s+const-string p1, "'+key+r'"\s+invoke-static [^\n]*Settings\$System;->put[^\n]+$'),
         '    '+prefs+f'''
    invoke-interface {{v0}}, Landroid/content/SharedPreferences;->edit()Landroid/content/SharedPreferences$Editor;
    move-result-object v0
    invoke-interface {{v0,v1,p2}}, Landroid/content/SharedPreferences$Editor;->put{kind}(Ljava/lang/String;{typ})Landroid/content/SharedPreferences$Editor;
    invoke-interface {{v0}}, Landroid/content/SharedPreferences$Editor;->apply()V
    sget-object v1, L{cls};->{uri}:Landroid/net/Uri;
    invoke-virtual {{p0,v2,v1}}, Landroid/database/ContentObserver;->dispatchChange(ZLandroid/net/Uri;)V''')
icon_pref('ea/b','h()Ljava/lang/String;','k','nothing_icon_pack','String',
          'const-string v2, "THEMED_ICONS_NOTHING"','g')
icon_pref('ea/h','n()Z','u','nothing_icon_pack_apply_status','Boolean',
          'const/4 v2, 0x0','k')
# Select Launcher's own circular ShapeModel when the user hasn't picked
# a shape. The empty key otherwise falls back to the OEM config_icon_mask.
edit('com.android.launcher3.graphics.ThemeManager',
     '''    check-cast v1, Ljava/lang/String;

    sget-object v2, Lcom/android/launcher3/shapes/ShapesProvider;->INSTANCE:Lcom/android/launcher3/shapes/ShapesProvider;''',
     '''    check-cast v1, Ljava/lang/String;
    invoke-static {v1}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v2
    if-eqz v2, :keep_explicit_shape
    const-string v1, "circle"
    :keep_explicit_shape
    sget-object v2, Lcom/android/launcher3/shapes/ShapesProvider;->INSTANCE:Lcom/android/launcher3/shapes/ShapesProvider;''')
# Cached BitmapInfo, including app-drawer previews, may be drawn without
# ThemeManager. Build its shared mask and shadow from the same circle.
edit('com.android.launcher3.icons.BaseIconFactory$Companion',
     re.compile(r'(?ms)^    :try_start_20\n.*?^    const-string v3, "getIconMask\(\.\.\.\)"$'),
     '''    :try_start_20
    new-instance v0, Lcom/android/launcher3/graphics/ShapeDelegate$Circle;
    invoke-direct {v0}, Lcom/android/launcher3/graphics/ShapeDelegate$Circle;-><init>()V
    int-to-float v2, p1
    invoke-virtual {v0, v2}, Lcom/android/launcher3/graphics/ShapeDelegate$Circle;->getPath(F)Landroid/graphics/Path;
    move-result-object v0
    const/4 v2, 0x0
    const-string v3, "circle icon mask"''')
# OEM PackageItemInfo.loadIcon can flatten even adaptive icons into
# pre-framed artwork. For themed icons use the original activity resource
# first. Keep the existing fallback for missing, legacy or profile icons.
edit('com.android.launcher3.icons.LauncherIconProvider',
     '    const-string v2, "use_density_xxxhigh"',
     '''    iget-object v2, p0, Lcom/android/launcher3/icons/LauncherIconProvider;->iconPackManager:Laa/h;
    invoke-virtual {v2}, Laa/h;->z()Z
    move-result v2
    if-eqz v2, :port_platform_icon
    iget-object v2, v1, Landroid/content/pm/ComponentInfo;->applicationInfo:Landroid/content/pm/ApplicationInfo;
    invoke-virtual {p0, v1, v2, p3}, Lcom/android/launcher3/icons/IconProvider;->loadPackageIcon(Landroid/content/pm/PackageItemInfo;Landroid/content/pm/ApplicationInfo;I)Landroid/graphics/drawable/Drawable;
    move-result-object v2
    instance-of v3, v2, Landroid/graphics/drawable/AdaptiveIconDrawable;
    if-eqz v3, :port_platform_icon
    return-object v2
    :port_platform_icon
    const-string v2, "use_density_xxxhigh"''')
# Refresh only cached icon bitmaps on the in-place update.
edit('com.android.launcher3.icons.cache.BaseIconCache',
     'const/4 v0, 0x3\n\n    sput v0, Lcom/android/launcher3/icons/cache/BaseIconCache;->NT_ICON_VERSION:I',
     'const/4 v0, 0x5\n\n    sput v0, Lcom/android/launcher3/icons/cache/BaseIconCache;->NT_ICON_VERSION:I')
# On One UI the final Back fling references a private FloatValueHolder
# constructor. Finish through this callback's normal compatibility path.
method('u3.c','onBackInvoked()V','''invoke-virtual {p0}, Lu3/c;->onBackInvokedCompat()V
    invoke-direct {p0}, Lu3/c;->e()V
    return-void''',0)
edit('ea.b','invoke-virtual {v1, p1, v0, p0}, Landroid/content/ContentResolver;->registerContentObserver(Landroid/net/Uri;ZLandroid/database/ContentObserver;)V','nop')
edit('ea.h',re.compile(r'(?ms)^    sget-object p1, Lea/h;->k:Landroid/net/Uri;.*?^    invoke-direct \{p0, p1\}, Lea/h;->q\(Landroid/net/Uri;\)V'), '')
# Before Android 16 the gesture still supplies position, edge and progress,
# but has neither a frame timestamp nor the timestamped BackEvent constructor.
edit('u3.c',re.compile(r'(?ms)(^\.method public final onBackStarted\(.*?^    invoke-direct \{p0\}, Lu3/c;->e\(\)V\n)'),
     r'''\1
    sget v0, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v1, 36
    if-ge v0, v1, :port_timed_start
    invoke-virtual {p0, p1}, Lu3/c;->onBackStartedCompat(Landroid/window/BackEvent;)V
    return-void

    :port_timed_start
''')
edit('u3.c', re.compile(r'(?ms)(^\.method public final onBackProgressed\(.*?->getSwipeEdge\(\)I\s+move-result v6\n)'),
     r'''\1
    sget v0, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v1, 36
    if-ge v0, v1, :port_timed_progress
    invoke-direct/range {v2 .. v6}, Landroid/window/BackEvent;-><init>(FFFI)V
    invoke-virtual {p0, v2}, Lu3/c;->onBackProgressedCompat(Landroid/window/BackEvent;)V
    return-void

    :port_timed_progress
''')
# WidgetHostView visibility notifications arrived in 36.1. Use the major
# version boundary where the hooks are guaranteed, including on OEM builds.
edit('com.android.launcher3.widget.WidgetVisibilityTracker',
     re.compile(r'(?m)^(\.method private final updateVisibility\(\)V\n    \.registers 10\n)'),
     r'''\1
    sget v0, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v1, 37
    if-ge v0, v1, :port_visibility
    return-void
    :port_visibility
''')
# The local selection supersedes the old system-wide migration. No writes
# to the vendor force-render flag, and no changes to package verification.
edit('ea.h',re.compile(r'(?ms)^\.method private final c\(\)I\n.*?^\.end method'), '')
zero('ea.h','v(Landroid/content/Context;Z)Z')
# Offer the optional file picker only after the launcher's wallpaper policy check.
wallpaper_intent = '''    invoke-direct {p0, p1, p2}, Lnd/d;->h(Landroid/content/Context;F)Landroid/content/Intent;

    move-result-object v3

    if-eqz v3, :cond_14'''
edit('nd.d', wallpaper_intent, wallpaper_intent + '''

    invoke-static {p1, v3}, Llocal/port/motion/HomeSettings;->wallpapers(Landroid/content/Context;Landroid/content/Intent;)Z
    move-result v0
    if-nez v0, :cond_14''')
# Route the workspace's Customization shortcut to the built-in settings.
method('nd.d','J(Landroid/view/View;)V','''invoke-virtual {p1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    new-instance v1, Landroid/content/Intent;
    const-class v2, Lcom/nothing/launcher/setting/wallpaper/CustomisationSettingsActivity;
    invoke-direct {v1,v0,v2}, Landroid/content/Intent;-><init>(Landroid/content/Context;Ljava/lang/Class;)V
    const/high16 v2, 0x10000000
    invoke-virtual {v1,v2}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;
    invoke-virtual {p0,p1}, Lnd/d;->e(Landroid/view/View;)Landroid/os/Bundle;
    move-result-object v2
    invoke-virtual {v0,v1,v2}, Landroid/content/Context;->startActivity(Landroid/content/Intent;Landroid/os/Bundle;)V
    return-void''',3)
# The Icon Pack row is opened from an Activity. Keep it in that task so
# tapping it again always navigates to the picker, even after going Home.
edit('nd.d', '''const/high16 v0, 0x10000000

    invoke-virtual {v3, v0}, Landroid/content/Intent;->addFlags(I)Landroid/content/Intent;''', '')
# The picker uses a sandboxed preview context. Reuse Launcher's display
# fallback for non-visual contexts before computing insets.
edit('com.android.launcher3.preview.LauncherPreviewRenderer',
     'invoke-virtual {p0}, Landroid/content/Context;->getDisplay()Landroid/view/Display;',
     '''sget-object v0, Lcom/android/launcher3/util/window/WindowManagerProxy;->INSTANCE:Lcom/android/launcher3/util/DaggerSingletonObject;
    invoke-virtual {v0,p0}, Lcom/android/launcher3/util/DaggerSingletonObject;->get(Landroid/content/Context;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lcom/android/launcher3/util/window/WindowManagerProxy;
    invoke-virtual {v0,p0}, Lcom/android/launcher3/util/window/WindowManagerProxy;->getDisplay(Landroid/content/Context;)Landroid/view/Display;''')
# DocumentsUI's legacy white folder casts a long shadow on a blue plate.
# Let the existing mono renderer sample the composite for that fallback,
# instead of separating white-on-transparent into an almost empty glyph.
edit('ja.g', '''.method public final f(Ljava/lang/String;)Z
    .registers 2''','''.method public final f(Ljava/lang/String;)Z
    .registers 2
    const-string p0, "com.google.android.documentsui"
    invoke-virtual {p0,p1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result p0
    if-eqz p0, :other_package
    return p0
    :other_package''')
edit('com.android.quickstep.QuickstepProcessInitializer',re.compile(r'(?ms)^    sget v0, Landroid/view/ThreadedRenderer;->EGL_CONTEXT_PRIORITY_HIGH_IMG:I.*?^    return-void'),'    return-void')
no('com.nothing.launcher.ossupport.onlineconfig.ConfigLoader','init(Landroid/content/Context;Ljava/util/function/Consumer;)V')
# The Android 17 DesktopMode framework is not part of a regular launcher.
method('f5.f','<init>(Landroid/content/Context;)V','invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n    return-void')
for sig in ['a()Z','b(Landroid/view/Display;)Z','c(I)Z','m()Z']:zero('f5.f',sig)
no('f5.f','destroy()V')
wm='com.android.quickstep.util.SystemWindowManagerProxy'
base='Lcom/android/launcher3/util/window/WindowManagerProxy;'
zero(wm,'showDesktopTaskbarForFreeformDisplay(Landroid/content/Context;)Z')
zero(wm,'isDisplayDesktopFirst(Landroid/content/Context;)Z')
edit(wm,'const/4 v0, 0x1\n\n    invoke-direct {p0, v0}', 'const/4 v0, 0x0\n\n    invoke-direct {p0, v0}')
def publicwm():
    return '''const-class v0, Landroid/view/WindowManager;
    invoke-virtual {p1, v0}, Landroid/content/Context;->getSystemService(Ljava/lang/Class;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/view/WindowManager;
    invoke-interface {v0}, Landroid/view/WindowManager;->getMaximumWindowMetrics()Landroid/view/WindowMetrics;
    move-result-object v0
    '''
method(wm,'estimateInternalDisplayBounds(Landroid/content/Context;)Landroid/util/ArrayMap;','''new-instance v0, Landroid/util/ArrayMap;
    invoke-direct {v0}, Landroid/util/ArrayMap;-><init>()V
    invoke-virtual {p0, p1}, Lcom/android/launcher3/util/window/WindowManagerProxy;->getDisplayInfo(Landroid/content/Context;)Lcom/android/launcher3/util/window/CachedDisplayInfo;
    move-result-object v1
    invoke-virtual {p0, p1, v1}, Lcom/android/launcher3/util/window/WindowManagerProxy;->estimateWindowBounds(Landroid/content/Context;Lcom/android/launcher3/util/window/CachedDisplayInfo;)Ljava/util/List;
    move-result-object v2
    invoke-virtual {v0, v1, v2}, Landroid/util/ArrayMap;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    return-object v0''',3)
method(wm,'getCurrentBounds(Landroid/content/Context;)Landroid/graphics/Rect;',publicwm()+'''invoke-virtual {v0}, Landroid/view/WindowMetrics;->getBounds()Landroid/graphics/Rect;
    move-result-object v0
    return-object v0''')
method(wm,'getRotation(Landroid/content/Context;)I','''invoke-virtual {p0,p1}, Lcom/android/launcher3/util/window/WindowManagerProxy;->getDisplay(Landroid/content/Context;)Landroid/view/Display;
    move-result-object v0
    invoke-virtual {v0}, Landroid/view/Display;->getRotation()I
    move-result v0
    return v0''')
method(wm,'getStatusBarHeight(Landroid/content/Context;ZI)I',publicwm()+'''invoke-virtual {v0}, Landroid/view/WindowMetrics;->getWindowInsets()Landroid/view/WindowInsets;
    move-result-object v0
    invoke-static {}, Landroid/view/WindowInsets$Type;->statusBars()I
    move-result v1
    invoke-virtual {v0,v1}, Landroid/view/WindowInsets;->getInsetsIgnoringVisibility(I)Landroid/graphics/Insets;
    move-result-object v0
    iget v0, v0, Landroid/graphics/Insets;->top:I
    return v0''',2)
method(wm,'rotateCutout(Landroid/view/DisplayCutout;IIII)Landroid/view/DisplayCutout;','return-object p1')
# Always use release behavior for the user-installed build.
for cls,n in [('com.android.systemui.shared.plugins.BuildVariant',2),('com.android.systemui.shared.plugins.PluginEnvironment',1),('t3.g',1),('d5.b',2),('m0.p',1)]:
    edit(cls,re.compile(r'sget-boolean ([vp]\d+), Landroid/os/Build;->IS_(USER|ENG|USERDEBUG|DEBUGGABLE):Z'),lambda m:'const/16 '+m[1]+', '+str(int(m[2]=='USER')),n)
null('com.android.launcher3.dagger.StaticObjectModule','provideComputerControlExtensions(Landroid/content/Context;)Lr0/b;')
method('com.android.launcher3.dagger.StaticObjectModule','provideWindowBlurState(Lcom/android/launcher3/util/DaggerSingletonTracker;)Lcom/android/launcher3/util/ListenableRef;','''new-instance v0, Lcom/android/launcher3/util/MutableListenableRef;
    sget-object v1, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;
    invoke-direct {v0, v1}, Lcom/android/launcher3/util/MutableListenableRef;-><init>(Ljava/lang/Object;)V
    invoke-virtual {v0}, Lcom/android/launcher3/util/MutableListenableRef;->asListenable()Lcom/android/launcher3/util/ListenableRef;
    move-result-object v0
    return-object v0''',2)
qs='com.android.launcher3.uioverrides.QuickstepLauncher'
edit(qs,re.compile(r'(?m)^    invoke-virtual .*Landroid/view/Window;->addPrivateFlags\(I\)V$'),'    nop')
depth='com.android.quickstep.util.BaseDepthControllerImpl'
edit(depth,re.compile(r'(?ms)^    new-instance v3, Landroid/gui/EarlyWakeupInfo;.*?->mEarlyWakeupInfo:Landroid/gui/EarlyWakeupInfo;'),'')
edit(depth,re.compile(r'(?ms)^    new-instance v0, Landroid/os/Binder;.*?Landroid/gui/EarlyWakeupInfo;->trace:Ljava/lang/String;'),'')
for methodname in ['setEarlyWakeup(Landroid/view/SurfaceControl$Transaction;Z)V','setEarlyWakeup(Z)V','applyDepthAndBlur(Lcom/android/quickstep/util/SurfaceTransaction;ZZ)V','resetWallpaperZoomOut()V','setBaseSurface(Landroid/view/SurfaceControl;)V']:no(depth,methodname)
zero(depth,'shouldBlur()Z')
for m in 'cdfimo':zero('f5.c',m+'(Landroid/content/Context;)Z')
api='com.android.launcher3.uioverrides.SystemApiWrapper'
null(api,'getPrivateSpaceSettingsIntent()Landroid/content/Intent;')
method(api,'getActivityOverrides()Ljava/util/Map;','''invoke-static {}, Ljava/util/Collections;->emptyMap()Ljava/util/Map;
    move-result-object v0
    return-object v0''')
method(api,'createFadeOutAnimOptions()Landroid/app/ActivityOptions;','''invoke-static {}, Landroid/app/ActivityOptions;->makeBasic()Landroid/app/ActivityOptions;
    move-result-object v0
    return-object v0''')
method(api,'assignDefaultHomeRole(Landroid/content/Context;)V','''invoke-static {p1}, Llocal/port/motion/HomeSettings;->show(Landroid/content/Context;)V
    return-void''',0)
zero(api,'isNonResizeableActivity(Landroid/content/pm/LauncherActivityInfo;)Z')
# Contextual Search is owned by System UI. Phones advertising the Google
# feature would otherwise construct a hidden IIntentSender.Stub even when
# starting Home as an ordinary app. Keep the manager's default inactive
# state and skip the system-only receiver, observers and binder callbacks.
search='com.android.quickstep.util.ContextualSearchStateManager'
edit(search, re.compile(
    r'(?ms)(^    iput-object p4, p0, Lcom/android/quickstep/util/ContextualSearchStateManager;->mTopTaskTracker:Lcom/android/quickstep/TopTaskTracker;\n)'
    r'\s+invoke-virtual \{p1\}, Landroid/content/Context;->getPackageManager\(\)Landroid/content/pm/PackageManager;'
    r'\s+move-result-object p1\s+const-string p4, "com.google.android.feature.CONTEXTUAL_SEARCH".*?^\.end method'),
    r'\1    return-void\n.end method')
# TouchInteractionHandler can call these again outside the constructor.
for action in ('register','unregister'):
    no(search,action+'SearchScreenSystemAction()V')
# A device with pending installs enters both of these loader paths. The
# SessionInfo fields are private framework implementation details. Use the
# same public getters that InstallSessionTracker uses instead.
session='Landroid/content/pm/PackageInstaller$SessionInfo;'
def session_getter(match):
    kind,dst,src,field,descriptor = match.groups()
    getter = 'get'+field[0].upper()+field[1:]
    return (f'invoke-virtual {{{src}}}, {session}->{getter}(){descriptor}\n'
            f'    move-result{kind or ""} {dst}')
read_session = re.compile(
    r'iget(-object)? (\w+), (\w+), '+re.escape(session)+
    r'->(installerPackageName|appPackageName|installReason):(Ljava/lang/String;|I)')
for cls in ('model.FirstScreenBroadcastHelper','pm.InstallSessionHelper'):
    edit('com.android.launcher3.'+cls,read_session,session_getter,3)
# Android itself handles Recents. Do not listen for tasks or read snapshots.
def plain(cls):method(cls,'<init>()V','invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n    return-void')
tl='com.android.systemui.shared.system.TaskStackChangeListeners'
plain(tl)
for name in ['register','unregister']:no(tl,name+'TaskStackListener(Lcom/android/systemui/shared/system/TaskStackChangeListener;)V')
am='com.android.systemui.shared.system.ActivityManagerWrapper'
plain(am)
for args in ['','Z']:null(am,'getRunningTask('+args+')Landroid/app/ActivityManager$RunningTaskInfo;')
for args in ['Z','ZI']:method(am,'getRunningTasks('+args+')[Landroid/app/ActivityManager$RunningTaskInfo;','const/4 v0, 0x0\n    new-array v0, v0, [Landroid/app/ActivityManager$RunningTaskInfo;\n    return-object v0')
no(am,'invalidateHomeTaskSnapshot(Landroid/app/Activity;)V')
no(am,'closeSystemWindows(Ljava/lang/String;)V')
method(am,'getCurrentUserId()I','invoke-static {}, Landroid/os/Process;->myUid()I\n    move-result v0\n    const v1, 100000\n    div-int/2addr v0, v1\n    return v0',2)
method('i0.u','<init>(Landroid/view/IWindowManager;Lqf/p0;Li0/i;)V','''invoke-direct {p0}, Ljava/lang/Object;-><init>()V
    const/4 v0, 0x0
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    invoke-static {v0}, Ljava/util/Collections;->singleton(Ljava/lang/Object;)Ljava/util/Set;
    move-result-object v0
    invoke-static {v0}, Ltf/r0;->a(Ljava/lang/Object;)Ltf/b0;
    move-result-object v0
    iput-object v0, p0, Li0/u;->d:Ltf/p0;
    return-void''')
null('q9.n','c(ILandroid/graphics/Rect;)Landroid/graphics/Bitmap;')
edit('i0.l$b','invoke-virtual {v2, p1, v4, v5, v6}, Landroid/hardware/display/DisplayManager;->registerDisplayListener(Landroid/hardware/display/DisplayManager$DisplayListener;Landroid/os/Handler;J)V','invoke-virtual {v2, p1, v4}, Landroid/hardware/display/DisplayManager;->registerDisplayListener(Landroid/hardware/display/DisplayManager$DisplayListener;Landroid/os/Handler;)V')
edit('i0.l$d','invoke-virtual/range {v4 .. v10}, Landroid/hardware/display/DisplayManager;->registerDisplayListener(Landroid/hardware/display/DisplayManager$DisplayListener;Landroid/os/Handler;JJ)V','invoke-virtual {v4, v5, v6}, Landroid/hardware/display/DisplayManager;->registerDisplayListener(Landroid/hardware/display/DisplayManager$DisplayListener;Landroid/os/Handler;)V')
edit('i0.l','invoke-virtual {p0}, Landroid/view/Display;->getType()I\n\n    move-result p0','const/4 p0, 0x1')
# Only track the primary phone display in the non-system launcher.
def group(pattern,regex,subst):
    for name in subprocess.check_output(['rg','--no-config','--no-ignore','-l',pattern,'sm'],text=True).splitlines():
        file=Path(name);cls='/'.join(file.with_suffix('').parts[2:])
        text = changes[cls] if cls in changes else file.read_text();r=re.compile(regex,re.M)
        count=len(r.findall(text))
        if count:edit(cls,r,subst,count)
group(r'Landroid/(content/Context|app/Activity|view/ContextThemeWrapper);->getDisplayId\(',r'^    invoke-virtual(?:/range)? .*Landroid/(?:content/Context|app/Activity|view/ContextThemeWrapper);->getDisplayId\(\)I\s+move-result (\w+)$',r'    const/16 \1, 0x0')
# Platform-only experiments have no meaning when System UI owns Recents.
desktop=r'Landroid/window/Desktop(?:Mode|Experience)Flags'
group(desktop,r'^    sget-object (\w+), Landroid/window/Desktop(?:Mode|Experience)Flags;->.*$',r'    const/16 \1, 0x0')
group(desktop,r'^    invoke-(?:virtual|static).*Landroid/window/Desktop(?:Mode|Experience)Flags(?:\$Desktop\w+Flag)?;->\w+\(\)Z\s+move-result (\w+)$',r'    const/16 \1, 0x0')
group('hidden_from_bootclasspath/com/android/window/flags/Flags',r'^    invoke-static .*Lcom/android/internal/hidden_from_bootclasspath/com/android/window/flags/Flags;->\w+\(\)Z\s+move-result (\w+)$',r'    const/16 \1, 0x0')
group(desktop,r'^    new-instance (\w+), Landroid/window/Desktop(?:Mode|Experience)Flags\$Desktop\w+Flag;$',r'    const/16 \1, 0x0')
group(desktop,r'^    invoke-direct .*Landroid/window/Desktop(?:Mode|Experience)Flags\$Desktop\w+Flag;-><init>.*$','    nop')
edit('com.android.quickstep.RecentsAnimationDeviceState',re.compile(r'(?ms)^    :try_start_b4\n.*?^    :try_end_cc'),'    :try_start_b4\n    nop\n    :try_end_cc')
zero(api,'supportsMultiInstance(Landroid/content/pm/LauncherActivityInfo;)Z')
def emptylist(cls,sig):method(cls,sig,'''invoke-static {}, Ljava/util/Collections;->emptyList()Ljava/util/List;
    move-result-object v0
    return-object v0''')
emptylist('com.android.launcher3.dagger.TaskOverlayModule_ProvidePerTaskShortcutFactoriesFactory','get()Ljava/util/List;')
def from_nt(sig,args='p0'):
    method(qs,sig,'invoke-super {'+args+'}, Lcom/nothing/launcher/NTLauncher;->'+sig+'\n    move-result-object v0\n    return-object v0')
from_nt('createTouchControllers()[Lcom/android/launcher3/util/TouchController;')
from_nt('getActivityLaunchOptions(Landroid/view/View;Lcom/android/launcher3/model/data/ItemInfo;)Lcom/android/launcher3/util/ActivityOptionsWrapper;','p0, p1, p2')
# Pass ordinary launcher app clicks to the icon-to-window bridge. Keep the
# caller's display selection, intent, callbacks and all non-app launch options.
ac = 'com.android.launcher3.views.ActivityContext'
hook = '''    instance-of v0, p0, Lcom/android/launcher3/Launcher;
    if-eqz v0, :port_fallback
    if-eqz p2, :port_fallback
    iget v0, p2, Lcom/android/launcher3/model/data/ItemInfo;->itemType:I
    if-nez v0, :port_fallback
    instance-of v0, p1, Lcom/android/launcher3/BubbleTextView;
    if-eqz v0, :port_fallback
    move-object v0, p1
    check-cast v0, Lcom/android/launcher3/BubbleTextView;
    invoke-virtual {v0}, Lcom/android/launcher3/BubbleTextView;->getIcon()Lcom/android/launcher3/icons/FastBitmapDrawable;
    move-result-object v1
    if-eqz v1, :port_fallback
    new-instance v2, Landroid/graphics/Rect;
    invoke-direct {v2}, Landroid/graphics/Rect;-><init>()V
    invoke-virtual {v0, v2}, Lcom/android/launcher3/BubbleTextView;->getIconBounds(Landroid/graphics/Rect;)V
    invoke-static {p1, v1, v2}, Llocal/port/motion/IconLaunch;->open(Landroid/view/View;Landroid/graphics/drawable/Drawable;Landroid/graphics/Rect;)Landroid/app/ActivityOptions;
    move-result-object v0
    if-eqz v0, :port_fallback
    move-object p0, v0
    const/4 v1, 0x0
    goto :port_options

    :port_fallback
'''
edit(ac, re.compile(r'(?ms)^(\.method public getActivityLaunchOptions\([^\n]*\n    \.registers 6\n.*?^    \.end annotation\n\n)(?=    invoke-virtual \{p1\}, Landroid/view/View;->getMeasuredWidth)'),
     lambda match: match[1] + hook)
edit(ac, re.compile(r'(?m)^(    invoke-static .*->makeClipRevealAnimation[^\n]+\s+move-result-object p0\n)'),
     r'\1    :port_options\n')
edit('com.android.launcher3.Launcher',
     re.compile(r'(?m)^(\.method protected on(?:Resume|Stop)\(\)V\n    \.registers 4\n)'),
     r'\1    invoke-static {p0}, Llocal/port/motion/IconLaunch;->clear(Landroid/app/Activity;)V\n', 2)
# A foreign Recents host may interrupt its spring without releasing the icon
# surface. Keep the workspace icon painted and pass only its bounds. The
# contract accepts a null SurfaceControl, so no finish message is needed.
method('com.android.launcher3.views.FloatingSurfaceView',
       'show(Lcom/android/launcher3/Launcher;Lcom/android/launcher3/GestureNavContract;)V',
       '''new-instance v0, Landroid/graphics/RectF;
    invoke-direct {v0}, Landroid/graphics/RectF;-><init>()V
    iget-object v1, p1, Lcom/android/launcher3/GestureNavContract;->stableViewInfo:Lcom/android/launcher3/util/StableViewInfo;
    iget-object v2, p1, Lcom/android/launcher3/GestureNavContract;->componentName:Landroid/content/ComponentName;
    invoke-virtual {v2}, Landroid/content/ComponentName;->getPackageName()Ljava/lang/String;
    move-result-object v2
    iget-object v3, p1, Lcom/android/launcher3/GestureNavContract;->user:Landroid/os/UserHandle;
    invoke-virtual {p0, v1, v2, v3}, Lcom/android/launcher3/Launcher;->getFirstHomeElementForAppClose(Lcom/android/launcher3/util/StableViewInfo;Ljava/lang/String;Landroid/os/UserHandle;)Landroid/view/View;
    move-result-object v1
    if-eqz v1, :send_position
    invoke-virtual {v1}, Landroid/view/View;->isAttachedToWindow()Z
    move-result v2
    if-eqz v2, :send_position
    invoke-virtual {v1}, Landroid/view/View;->isLaidOut()Z
    move-result v2
    if-eqz v2, :send_position
    new-instance v3, Landroid/graphics/Rect;
    invoke-direct {v3}, Landroid/graphics/Rect;-><init>()V
    const/4 v2, 0x0
    invoke-static {p0, v1, v2, v0, v3}, Lcom/android/launcher3/views/FloatingIconView;->getLocationBoundsForView(Lcom/android/launcher3/Launcher;Landroid/view/View;ZLandroid/graphics/RectF;Landroid/graphics/Rect;)V
    :send_position
    const/4 v2, 0x0
    invoke-virtual {p1, v0, p0, v2}, Lcom/android/launcher3/GestureNavContract;->sendEndPosition(Landroid/graphics/RectF;Lcom/android/launcher3/views/ActivityContext;Landroid/view/SurfaceControl;)V
    return-void''', locals=4)
tm='com.android.launcher3.QuickstepTransitionManager'
for what in ['Animations','Transitions']:
    for prefix in ['register','unregister']:no(tm,prefix+'Remote'+what+'()V')
edit(tm,re.compile(r'invoke-static \{p1\}, Lcom/android/internal/util/LatencyTracker;->getInstance.*\n\n    move-result-object v0'),'const/4 v0, 0x0')
edit(tm,re.compile(r'invoke-virtual [^\n]*Lcom/android/internal/util/LatencyTracker;->onActionEnd\(I\)V'),'nop')
bi='com/android/quickstep/BaseContainerInterface'
edit(bi,re.compile(r'invoke-virtual (\{[^}]+\}), Landroid/graphics/Rect;->inset\(Landroid/graphics/Rect;\)V'),r'invoke-static \1, Lcom/android/quickstep/BaseContainerInterface;->insetAppRect(Landroid/graphics/Rect;Landroid/graphics/Rect;)V',2)
changes[bi]+='''
.method public static insetAppRect(Landroid/graphics/Rect;Landroid/graphics/Rect;)V
    .locals 4
    iget v0, p1, Landroid/graphics/Rect;->left:I
    iget v1, p1, Landroid/graphics/Rect;->top:I
    iget v2, p1, Landroid/graphics/Rect;->right:I
    iget v3, p1, Landroid/graphics/Rect;->bottom:I
    invoke-virtual {p0,v0,v1,v2,v3}, Landroid/graphics/Rect;->inset(IIII)V
    return-void
.end method
'''
edit(tm,'new-instance v3, Lcom/android/quickstep/LauncherBackAnimationController;','const/4 v3, 0x0')
edit(tm,re.compile(r'(?m)^    invoke-.*Lcom/android/quickstep/LauncherBackAnimationController;->.*'),'    nop',3)
zero('com.android.launcher3.Flags','appLaunchBlur()Z')
no('com.android.quickstep.util.SurfaceTransactionApplier','initialize(Landroid/view/View;)V')
for event in ['addListener$lambda$0','removeListener$lambda$1']:no('com.android.quickstep.util.GestureExclusionManager',event+'(Lcom/android/quickstep/util/GestureExclusionManager;)V')
edit('com.android.quickstep.util.GestureExclusionManager',re.compile(r'(?ms)^    new-instance p1, Lcom/android/quickstep/util/GestureExclusionManager\$exclusionListener\$1;.*?->exclusionListener:Landroid/view/ISystemGestureExclusionListener\$Stub;'),'')
edit(qs,re.compile(r'(?ms)^    invoke-static \{p0\}, Lm0/p;->d\(Landroid/content/Context;\)Lm0/g;.*?->mViewCapture:Landroid/media/permission/SafeCloseable;'),'')
edit(qs,re.compile(r'(?m)^    invoke-static [^\n]*Landroid/view/View;->setTrace.*$'),'    nop',2)
edit(qs,'Landroid/os/Bundle;->getIBinder(Ljava/lang/String;)Landroid/os/IBinder;','Landroid/os/Bundle;->getBinder(Ljava/lang/String;)Landroid/os/IBinder;')
method('h9.s','x(Landroid/content/Context;Z)Z','return p1')
no('com.android.launcher3.statehandlers.DepthController','addOnDrawListener()V')
group('Ljava/lang/Thread;->threadId','Ljava/lang/Thread;->threadId','Ljava/lang/Thread;->getId')
# Public sourceDir identifies a specific installation. Include icon ID in cache key.
for prov in ['IconProvider','LauncherIconProviderImpl']:
    edit('com.android.launcher3.icons.'+prov,'iget-wide v1, p1, Landroid/content/pm/ApplicationInfo;->longVersionCode:J','iget v1, p1, Landroid/content/pm/ApplicationInfo;->icon:I\n    int-to-long v1, v1')
# On restricted Settings keys keep the default already supplied to SettingsCache.
sc='com.android.launcher3.util.SettingsCache'
edit(sc,'    const/4 v4, 0x1\n\n    if-eqz v2, :cond_22','    const/4 v4, 0x1\n\n    :try_cache\n    if-eqz v2, :cond_22')
edit(sc,'    :cond_41\n    return v3','''    :cond_41
    return v3
    :end_cache
    .catch Ljava/lang/SecurityException; {:try_cache .. :end_cache} :restricted
    :restricted
    move-exception v0
    return v1''')
group('Landroid/os/Trace;->',r'^    invoke-static[^\n]*Landroid/os/Trace;->(?:asyncTrace|instant|trace)[^\n]*\)V$',r'    nop')
# Keep the inherited launcher's standard accessibility title handling.
method(qs,'setTitle(Lcom/android/launcher3/LauncherState;)V','invoke-super {p0, p1}, Lcom/android/launcher3/Launcher;->setTitle(Lcom/android/launcher3/LauncherState;)V\n    return-void')
jank='com.android.systemui.shared.system.InteractionJankMonitorWrapper'
for sig in ['begin(Landroid/view/View;I)V','begin(Landroid/view/View;IJ)V','begin(Landroid/view/View;ILjava/lang/String;)V','cancel(I)V','end(I)V']:no(jank,sig)
zero(jank,'isInstrumenting(I)Z')
# Recents is managed by the device. Avoid framework-internal system decoration APIs.
contract='com.android.systemui.shared.system.QuickStepContract'
zero(contract,'getWindowCornerRadius(Landroid/content/Context;)F')
zero(contract,'supportsRoundedCornersOnWindows(Landroid/content/res/Resources;)Z')
no('com.android.launcher3.model.PredictorState','registerPredictor(Landroid/content/Context;Landroid/app/prediction/AppPredictionContext;Lcom/android/launcher3/LauncherModel;Lcf/o;)V')
edit('com.android.launcher3.icons.LauncherIconProviderImpl','Landroid/content/pm/ApplicationInfo;->roundIconRes:I','Landroid/content/pm/ApplicationInfo;->icon:I',2)
# Use the public LayoutParams constructor when inflating RemoteViews.
method('com.android.launcher3.widget.NavigableAppWidgetHostView','generateLayoutParams(Landroid/content/Context;Landroid/util/AttributeSet;)Landroid/view/ViewGroup$LayoutParams;','''new-instance v0, Landroid/widget/FrameLayout$LayoutParams;
    invoke-direct {v0, p1, p2}, Landroid/widget/FrameLayout$LayoutParams;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    return-object v0''')
from_nt('onCreateView(Landroid/view/View;Ljava/lang/String;Landroid/content/Context;Landroid/util/AttributeSet;)Landroid/view/View;','p0,p1,p2,p3,p4')
# In the absence of the OEM card service, open on standard Android widgets.
picker='com.nothing.launcher.widgets.view.NtWidgetPickerView'
for reg in ['p0','v0']:
    before=f'iget {reg}, p0, Lcom/nothing/launcher/widgets/view/NtWidgetPickerView;->ntWidgetsGridPage:I\n\n    invoke-virtual '
    edit(picker,before,before.replace('ntWidgetsGridPage','aospWidgetsGridPage'))
no(picker,'showEduView()V')
no(picker,'showArrowTipView()V')
# No vendor telemetry provider on a non-Nothing phone.
method('za.a','<init>(Landroid/content/Context;)V','invoke-direct {p0}, Ljava/lang/Object;-><init>()V\n    return-void')
for code in 'abc':zero('za.a',code+'(Ljava/lang/String;Landroid/os/Bundle;)Z')
edit('z7.k$a',re.compile(r'invoke-static \{v0\}, Lcom/nothing/experience/AppTracking;->getInstance[^\n]*\n\n    move-result-object v0'),'const/4 v0, 0x0')
# Use Launcher3's regular widget holder and host; the system variant
# relies on setListener / setAppWidgetHidden and a privileged shared host.
holder='com.android.launcher3.uioverrides.QuickstepWidgetHolder'
method(holder,'<init>(Landroid/content/Context;)V','''const/16 v0, 0x400
    invoke-direct {p0, p1, v0}, Lcom/android/launcher3/widget/LauncherWidgetHolder;-><init>(Landroid/content/Context;I)V
    return-void''')
edit(holder,re.compile(r'(?ms)^\.method (?:protected|public) (?:addOnUpdateListener|clearViews|clearWidgetViews|createViewInternal|deleteAppWidgetId|onScrollableChanged|recycleExistingView|shouldListen|stopListening|updateDeferredView)\(.*?^\.end method'),'',10)
# A Home recreation can attach an already-inflated widget before the new
# host starts listening. The regular holder may substitute a deferred view
# (or later a live view). Only the old view received prepareAppWidget during
# inflation. Prepare its replacement before Workspace needs the item tag,
# focus listener and display span. v6 is the current binding pair's ItemInfo.
attach = '''    invoke-virtual {v4, v5}, Lcom/android/launcher3/widget/LauncherWidgetHolder;->attachViewToHostAndGetAttachedView(Lcom/android/launcher3/widget/LauncherAppWidgetHostView;)Landroid/appwidget/AppWidgetHostView;

    move-result-object v4'''
edit('com.android.launcher3.Launcher', attach, attach + '''

    if-eq v4, v5, :port_widget_ready
    instance-of v5, v6, Lcom/android/launcher3/model/data/LauncherAppWidgetInfo;
    if-eqz v5, :port_widget_ready
    invoke-virtual {p0}, Lcom/android/launcher3/Launcher;->getItemInflater()Lcom/android/launcher3/util/ItemInflater;
    move-result-object v5
    move-object v8, v6
    check-cast v8, Lcom/android/launcher3/model/data/LauncherAppWidgetInfo;
    invoke-virtual {v5, v4, v8}, Lcom/android/launcher3/util/ItemInflater;->prepareAppWidget(Landroid/appwidget/AppWidgetHostView;Lcom/android/launcher3/model/data/LauncherAppWidgetInfo;)V
    :port_widget_ready''')
# The standard host can replay pending provider changes directly inside
# startListening(), including replacing an attached RemoteViews hierarchy.
# Keep both transitions ordered on the UI thread. Only the holder lifecycle
# moves here, not background inflation, provider queries or model loading.
for transition in ('startListening','stopListening'):
    edit('com.android.launcher3.widget.LauncherWidgetHolder',
         re.compile(r'(?m)^(\.method public '+transition+r'\(\)V\s+\.registers \d+\s+)'
                    r'invoke-static \{\}, Lcom/android/launcher3/widget/ListenableAppWidgetHost;'
                    r'->getWidgetHolderExecutor\(\)Lcom/android/launcher3/util/LooperExecutor;'
                    r'\s+move-result-object (v\d+)$'),
         r'\1sget-object \2, Lcom/android/launcher3/util/Executors;->MAIN_EXECUTOR:Lcom/android/launcher3/util/LooperExecutor;')
from_nt('makeDefaultActivityOptions(I)Lcom/android/launcher3/util/ActivityOptionsWrapper;','p0,p1')
# Let RemoteViews use the platform's normal click and pending-intent flow.
edit(qs,re.compile(r'(?ms)^    new-instance v2, Lcom/android/launcher3/uioverrides/QuickstepInteractionHandler;.*?->setOnViewCreationCallback\(Ljava/util/function/Consumer;\)V'),'')
method('com.nothing.launcher.setting.CommonBaseFragmentActivity','onCreate(Landroid/os/Bundle;)V','invoke-super {p0,p1}, Landroidx/fragment/app/FragmentActivity;->onCreate(Landroid/os/Bundle;)V\n    return-void')
zero(qs,'isOnBackInvokedCallbackEnabled()Z')
# No retry loops or binding waits without the vendor services.
def prepend(cls,sig,code):
    edit(cls,re.compile(r'(?m)^(\.method [^\n]+ '+re.escape(sig)+r'\n    \.registers \d+\n)'),lambda m:m[1]+'\n    '+code+'\n')
# Attach framework color tables before the launcher's own initialization.
prepend('com.nothing.launcher.NTLauncherApplication', 'onCreate()V',
        'invoke-static {p0}, Llocal/port/motion/DynamicColors;->install(Landroid/app/Application;)V')
appearance = 'com/nothing/launcher/setting/wallpaper/CustomisationSettingsFragment'
anchor = f'    iput p1, p0, L{appearance};->b:F'
edit(appearance, anchor, anchor + '''
    invoke-virtual {p0}, Landroidx/preference/PreferenceFragmentCompat;->getPreferenceScreen()Landroidx/preference/PreferenceScreen;
    move-result-object p1
    invoke-virtual {p1}, Landroidx/preference/Preference;->getContext()Landroid/content/Context;
    move-result-object v0
    new-instance p2, Landroidx/preference/Preference;
    invoke-direct {p2, v0}, Landroidx/preference/Preference;-><init>(Landroid/content/Context;)V
    const/4 v0, 0x0
    invoke-virtual {p2, v0}, Landroidx/preference/Preference;->setIconSpaceReserved(Z)V
    invoke-virtual {p2, v0}, Landroidx/preference/Preference;->setPersistent(Z)V
    const-string v0, "port_colors"
    invoke-virtual {p2, v0}, Landroidx/preference/Preference;->setKey(Ljava/lang/String;)V
    const-string v0, "Dynamic Color"
    invoke-virtual {p2, v0}, Landroidx/preference/Preference;->setTitle(Ljava/lang/CharSequence;)V
    invoke-static {}, Llocal/port/motion/DynamicColors;->summary()Ljava/lang/String;
    move-result-object v0
    invoke-virtual {p2, v0}, Landroidx/preference/Preference;->setSummary(Ljava/lang/CharSequence;)V
    invoke-virtual {p1, p2}, Landroidx/preference/PreferenceGroup;->addPreference(Landroidx/preference/Preference;)Z''')
prepend(appearance, 'onPreferenceTreeClick(Landroidx/preference/Preference;)Z',
        '''invoke-virtual {p1}, Landroidx/preference/Preference;->getKey()Ljava/lang/String;
    move-result-object v0
    const-string v1, "port_colors"
    invoke-virtual {v1, v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :port_existing_pref
    invoke-virtual {p0}, Landroidx/fragment/app/Fragment;->requireActivity()Landroidx/fragment/app/FragmentActivity;
    move-result-object v0
    invoke-static {v0}, Llocal/port/motion/DynamicColors;->show(Landroid/app/Activity;)V
    const/4 v0, 0x1
    return v0
    :port_existing_pref''')

prepend('n7.j','z(Landroid/content/Context;Ln7/j$b;)V','''invoke-virtual {p1}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
    move-result-object v0
    invoke-static {}, Ln7/j;->h()Landroid/content/Intent;
    move-result-object v1
    const/4 v2, 0x0
    invoke-virtual {v0,v1,v2}, Landroid/content/pm/PackageManager;->resolveService(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;
    move-result-object v0
    if-nez v0, :can_bind
    return-void
    :can_bind''')
prepend('n7.j','u(Lcf/k;)Z','''sget-boolean v0, Ln7/j;->d:Z
    if-nez v0, :can_bind
    return v0
    :can_bind''')
edit('tb.o','# instance fields','# instance fields\n.field private final hasSearch:Z')
edit('tb.o','    sget-object p0, Ltb/o;->j:Landroid/content/Intent;','''    sget-object v1, Ltb/o;->j:Landroid/content/Intent;
    invoke-virtual {p1}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
    move-result-object v2
    const/4 v3, 0x0
    invoke-virtual {v2,v1,v3}, Landroid/content/pm/PackageManager;->resolveService(Landroid/content/Intent;I)Landroid/content/pm/ResolveInfo;
    move-result-object v2
    if-nez v2, :can_search
    return-void
    :can_search
    const/4 v2, 0x1
    iput-boolean v2, p0, Ltb/o;->hasSearch:Z
    move-object p0, v1''')
for sig in ['c()V','d()V']:
    prepend('tb.o',sig,'''iget-boolean v0, p0, Ltb/o;->hasSearch:Z
    if-nez v0, :can_search
    return-void
    :can_search''')
# Change only the hotseat provider. The original host compares components
# and handles provider changes independently of workspace widget IDs.
if '--firefox' in sys.argv:
    prepend('sb.a','a(Landroid/content/Context;)Landroid/appwidget/AppWidgetProviderInfo;',
        '''invoke-static {p0}, Llocal/port/motion/DockSearch;->firefox(Landroid/content/Context;)Landroid/appwidget/AppWidgetProviderInfo;
    move-result-object v0
    if-eqz v0, :port_default_search
    return-object v0
    :port_default_search''')
    edit('com.nothing.launcher.widget.NTQsbWidgetHostView',
         re.compile(r'(?m)^(\.method protected prepareView\(Landroid/view/View;\)V\n)    \.registers 2$'),
         r'\1    .locals 1')
    edit('com.nothing.launcher.widget.NTQsbWidgetHostView',
         re.compile(r'(?m)^(    invoke-super \{p0, p1\}, Landroid/appwidget/AppWidgetHostView;->prepareView\(Landroid/view/View;\)V)$'),
         r"""\1
    invoke-static {p0,p1}, Llocal/port/motion/DockSearch;->fit(Landroid/appwidget/AppWidgetHostView;Landroid/view/View;)Z
    move-result v0
    if-eqz v0, :port_other_widget
    return-void
    :port_other_widget""")
# Project gestures using the active display refresh rate.
method('com.android.launcher3.util.window.RefreshRateTracker$Companion','getSingleFrameMs(Landroid/content/Context;)I','''const-class v0, Landroid/hardware/display/DisplayManager;
    invoke-virtual {p1,v0}, Landroid/content/Context;->getSystemService(Ljava/lang/Class;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/hardware/display/DisplayManager;
    const/4 v1, 0x0
    invoke-virtual {v0,v1}, Landroid/hardware/display/DisplayManager;->getDisplay(I)Landroid/view/Display;
    move-result-object v0
    if-eqz v0, :fallback
    invoke-virtual {v0}, Landroid/view/Display;->getRefreshRate()F
    move-result v0
    const/4 v1, 0x0
    cmpl-float v1,v0,v1
    if-lez v1, :fallback
    const v1, 0x447a0000
    div-float/2addr v1,v0
    float-to-int v1,v1
    if-lez v1, :fallback
    return v1
    :fallback
    const/16 v1, 0x10
    return v1''',2)
# TextClock is inflated under a restricted RemoteViews context and ignores
# fontFamily on some hosts. Load only our local companion's bundled typeface,
# through Resources, when the widget content is attached, never on each tick.
host='com/android/launcher3/widget/LauncherAppWidgetHostView'
at='    invoke-super {p0, p1}, Landroid/view/ViewGroup;->onViewAdded(Landroid/view/View;)V'
edit(host,at,at+'\n\n    invoke-direct {p0, p1}, L'+host+';->applyDotTypeface(Landroid/view/View;)V')
changes[host]+='''
.method private applyDotTypeface(Landroid/view/View;)V
    .locals 5
    instance-of v0,p1,Landroid/widget/LinearLayout;
    if-eqz v0,:done
    invoke-virtual {p0}, Landroid/appwidget/AppWidgetHostView;->getAppWidgetInfo()Landroid/appwidget/AppWidgetProviderInfo;
    move-result-object v0
    if-eqz v0,:done
    iget-object v0,v0,Landroid/appwidget/AppWidgetProviderInfo;->provider:Landroid/content/ComponentName;
    if-eqz v0,:done
    invoke-virtual {v0}, Landroid/content/ComponentName;->getPackageName()Ljava/lang/String;
    move-result-object v0
    const-string v1,"local.port.dotwidgets"
    invoke-virtual {v1,v0}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1,:done
    :start
    invoke-virtual {p0}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-virtual {v1}, Landroid/content/Context;->getPackageManager()Landroid/content/pm/PackageManager;
    move-result-object v1
    invoke-virtual {v1,v0}, Landroid/content/pm/PackageManager;->getResourcesForApplication(Ljava/lang/String;)Landroid/content/res/Resources;
    move-result-object v1
    const-string v2,"dots"
    const-string v3,"font"
    invoke-virtual {v1,v2,v3,v0}, Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I
    move-result v4
    if-nez v4,:have_font
    const-string v2,"ndot_57_aligned"
    const-string v3,"font"
    invoke-virtual {v1,v2,v3,v0}, Landroid/content/res/Resources;->getIdentifier(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)I
    move-result v4
    if-eqz v4,:done
    :have_font
    invoke-virtual {v1,v4}, Landroid/content/res/Resources;->getFont(I)Landroid/graphics/Typeface;
    move-result-object v0
    :end
    .catch Landroid/content/pm/PackageManager$NameNotFoundException; {:start .. :end} :done
    .catch Landroid/content/res/Resources$NotFoundException; {:start .. :end} :done
    check-cast p1,Landroid/widget/LinearLayout;
    invoke-virtual {p1}, Landroid/view/ViewGroup;->getChildCount()I
    move-result v1
    :again
    add-int/lit8 v1,v1,-1
    if-ltz v1,:done
    invoke-virtual {p1,v1}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;
    move-result-object v2
    instance-of v3,v2,Landroid/widget/TextClock;
    if-eqz v3,:again
    check-cast v2,Landroid/widget/TextClock;
    invoke-virtual {v2,v0}, Landroid/widget/TextView;->setTypeface(Landroid/graphics/Typeface;)V
    goto :again
    :done
    return-void
.end method
'''
# The public widget API supplies its own theme. Regional wallpaper
# color sampling is reserved for system launchers on recent Android.
no('com.nothing.launcher.widget.e','c()V')
for cls in ['com.nothing.launcher.widget.e','com.android.systemui.shared.regionsampling.RegionSampler']:
    edit(cls,'.implements Landroid/app/WallpaperManager$LocalWallpaperColorConsumer;','')
edit('com.android.systemui.shared.regionsampling.RegionSampler',re.compile(r'(?m)^    invoke-virtual .*Landroid/app/WallpaperManager;->(?:add|remove)OnColorsChangedListener\(Landroid/app/WallpaperManager\$LocalWallpaperColorConsumer;[^\n]*$'),'    nop',2)

# Only assemble the changed classes. Dex.java checks that each has an original.
root = Path('changed')
root.mkdir()
for cls, text in sorted(changes.items()):
    target = root / (cls + '.smali')
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(text)
print(' '.join(sorted({name + '.dex' for name in sources.values()})))
