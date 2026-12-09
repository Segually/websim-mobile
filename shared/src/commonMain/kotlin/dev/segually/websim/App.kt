package dev.segually.websim

import kotlinx.coroutines.launch
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import dev.segually.websim.auth.AuthManager
import dev.segually.websim.auth.AuthState
import dev.segually.websim.data.AppServices
import dev.segually.websim.data.ImageLoader
import dev.segually.websim.data.WebsimApi
import dev.segually.websim.theme.DarkPalette
import dev.segually.websim.theme.ThemeChoice
import dev.segually.websim.theme.LightPalette
import dev.segually.websim.theme.LocalWsPalette
import dev.segually.websim.theme.WsTheme
import dev.segually.websim.ui.components.rememberAvatar
import dev.segually.websim.ui.screens.AccountUi
import dev.segually.websim.ui.screens.SignedInDesktop
import dev.segually.websim.ui.screens.SignedInMobile
import org.jetbrains.compose.resources.decodeToImageBitmap
import dev.segually.websim.ui.screens.DesktopHome
import dev.segually.websim.ui.screens.LoginDialog
import dev.segually.websim.ui.screens.MobileHome

/**
 * Root. Two designs ship in the app and the layout follows orientation, not device type:
 * portrait → the site's mobile design, landscape (phone, tablet, foldable) → its desktop design.
 */
@Composable
fun App(auth: AuthManager, startWithLogin: Boolean = false, darkTheme: Boolean = isSystemInDarkTheme()) {
    // Settings → Theme: "auto" follows the system, like the site's select.
    val dark = when (ThemeChoice.mode) { "light" -> false; "dark" -> true; else -> darkTheme }
    CompositionLocalProvider(LocalWsPalette provides if (dark) DarkPalette else LightPalette) {
        AppContent(auth, startWithLogin)
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun AppContent(auth: AuthManager, startWithLogin: Boolean) {
    val state by auth.state.collectAsState()
    var showLogin by remember { mutableStateOf(startWithLogin) }

    val signedIn = state as? AuthState.SignedIn
    dev.segually.websim.data.DevSettings.attach(auth.platform.preferences)
    dev.segually.websim.ui.screens.DesktopDock.attach(auth.platform.preferences)
    // Developer setting "Anomalies": a main thread that can't keep a 250 ms timer on time is a stalled UI.
    val watchStalls = dev.segually.websim.data.DevSettings.anomalies
    LaunchedEffect(watchStalls) {
        if (!watchStalls) return@LaunchedEffect
        while (true) {
            val t = kotlin.time.TimeSource.Monotonic.markNow()
            kotlinx.coroutines.delay(250)
            val late = t.elapsedNow().inWholeMilliseconds - 250
            if (late > 700) dev.segually.websim.data.Anomalies.report("ui", "UI stalled for ~${late}ms (the main thread was blocked)")
        }
    }
    val services = remember(auth) { AppServices(WebsimApi(auth), ImageLoader(auth)) }
    LaunchedEffect(services) { dev.segually.websim.data.Prefetch.projects = services.images::prefetchProjects }
    LaunchedEffect(signedIn?.user?.id) { services.userId = signedIn?.user?.id; if (signedIn != null) services.warmUp() }
    LaunchedEffect(signedIn != null) { if (signedIn != null) showLogin = false }
    // The account socket keeps the unread dot and the credits dot current while the app is open (as the site does).
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    services.uiScope = scope
    androidx.compose.runtime.DisposableEffect(signedIn?.user?.id) {
        val live = if (signedIn != null) dev.segually.websim.data.LiveSocket(auth, scope) else null
        live?.start { e -> scope.launch { services.onLive(e) } }
        onDispose { live?.stop() }
    }

    val insets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val dir = LocalLayoutDirection.current
    val avatar = rememberAvatar(signedIn?.user?.avatarUrl) { url ->
        auth.fetchImage(url)?.let { bytes -> runCatching { bytes.decodeToImageBitmap() }.getOrNull() }
    }
    androidx.compose.runtime.SideEffect { services.me = signedIn?.user?.username; services.isAdmin = signedIn?.user?.isAdmin == true }
    val account = signedIn?.let { AccountUi(it.user.username ?: it.user.email ?: "", avatar) { dev.segually.websim.data.FeedCache.clear(); auth.signOut() } }

    // The system back gesture / button closes the topmost layer (the same layers, in the same order, that are stacked below), and only leaves the app from the home screen.
    androidx.compose.ui.backhandler.BackHandler(
        enabled = showLogin || services.feedbackOpen || services.profileMenuOpen || services.openPage != null || services.openProject != null || services.openProfile != null || services.builder != null,
    ) {
        when {
            services.openPage != null -> services.openPage = null
            services.feedbackOpen -> services.feedbackOpen = false
            services.profileMenuOpen -> services.profileMenuOpen = false
            services.openProject != null -> services.openProject = null
            services.openProfile != null -> services.openProfile = null
            services.builder != null -> services.closeBuilder()
            showLogin -> showLogin = false
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(WsTheme.colors.page)) {
        // Developer setting "Force layout": the phone or the desktop design whatever the window's shape.
        val landscape = when (dev.segually.websim.data.DevSettings.layout) { "phone" -> false; "desktop" -> true; else -> maxWidth > maxHeight }
        // Layers stack home < builder < profile < project < page. A lower layer's native video panels would draw through the layers above, so they stand down.
        val hasBuilder = services.builder != null; val hasProfile = services.openProfile != null; val hasProject = services.openProject != null; val hasPage = services.openPage != null
        // The layers over the home screen (builder, profile, project). On the desktop layout they sit beside the rail and docked panels, inside the shell.
        @Composable fun Layers(topInset: androidx.compose.ui.unit.Dp, bottomInset: androidx.compose.ui.unit.Dp) {
            services.builder?.let { info ->
                Box(Modifier.fillMaxSize().blockInput()) {
                    androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.screens.LocalVideoCovered provides (hasProfile || hasProject || hasPage)) {
                    dev.segually.websim.ui.screens.BuilderPage(info, services, landscape, topInset, bottomInset) { services.closeBuilder() }
                    }
                }
            }
            services.openProfile?.let { name ->
                Box(Modifier.fillMaxSize().blockInput()) {
                    androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.screens.LocalVideoCovered provides (hasProject || hasPage)) {
                    dev.segually.websim.ui.screens.ProfilePage(name, services, landscape, topInset, bottomInset) { services.openProfile = null }
                    }
                }
            }
            services.openProject?.let { open ->
                Box(Modifier.fillMaxSize().blockInput()) {
                    androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.screens.LocalVideoCovered provides hasPage) {
                    dev.segually.websim.ui.screens.ProjectPage(open, services, landscape, topInset, bottomInset) { services.openProject = null }
                    }
                }
            }
            // Above every page while the builder session is being created, so Create answers at once (a project page's native surface steps aside).
            if (services.builder == null && services.builderStarting) {
                dev.segually.websim.platform.ProjectOverlay.Cover()
                Box(Modifier.fillMaxSize().blockInput()) {
                    dev.segually.websim.ui.screens.BuilderShell(services, landscape, topInset, bottomInset)
                }
            }
        }
        androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.screens.LocalVideoCovered provides (hasBuilder || hasProfile || hasProject || hasPage)) {
        if (landscape && account != null) {
            dev.segually.websim.ui.screens.DesktopShell(
                services = services, account = account,
                topInset = insets.calculateTopPadding(), bottomInset = insets.calculateBottomPadding(),
                startInset = insets.calculateLeftPadding(dir), endInset = insets.calculateRightPadding(dir),
            ) { area ->
                androidx.compose.runtime.CompositionLocalProvider(dev.segually.websim.ui.screens.LocalVideoCovered provides (hasBuilder || hasProfile || hasProject || hasPage)) {
                    SignedInDesktop(width = maxWidth, area = area, account = account, services = services)
                }
                Layers(area.top, area.bottom)
            }
        } else if (account != null) {
            SignedInMobile(
                width = maxWidth,
                topInset = insets.calculateTopPadding(),
                bottomInset = insets.calculateBottomPadding(),
                account = account,
                services = services,
            )
        } else if (landscape) {
            DesktopHome(
                width = maxWidth,
                topInset = insets.calculateTopPadding(),
                startInset = insets.calculateLeftPadding(dir),
                endInset = insets.calculateRightPadding(dir),
                account = {},
                onLogIn = { showLogin = true },
                loggedIn = false,
                services = services,
            )
        } else {
            MobileHome(
                width = maxWidth,
                topInset = insets.calculateTopPadding(),
                bottomInset = insets.calculateBottomPadding(),
                account = {},
                onLogIn = { showLogin = true },
                loggedIn = false,
                services = services,
            )
        }

        }
        if (!(landscape && account != null)) Layers(insets.calculateTopPadding(), insets.calculateBottomPadding())

        services.openPage?.let { page ->
            dev.segually.websim.platform.ProjectOverlay.Cover()
            Box(Modifier.fillMaxSize().blockInput()) {
                dev.segually.websim.ui.screens.SitePage(page, services, landscape, insets.calculateTopPadding(), insets.calculateBottomPadding()) { services.openPage = null }
            }
        }

        if (account != null) dev.segually.websim.ui.screens.ProfileOverlay(services, account, mobile = !landscape, endInset = insets.calculateRightPadding(dir), bottomInset = insets.calculateBottomPadding(), startInset = insets.calculateLeftPadding(dir), topInset = insets.calculateTopPadding())

        // Toasts sit above every page, so one raised from a project, the builder or a dialog is never hidden under it.
        if (account != null) {
            if (landscape) dev.segually.websim.ui.screens.ToastHost(services, mobile = false, rightOffset = (if (dev.segually.websim.ui.screens.DesktopDock.railEdge == dev.segually.websim.ui.screens.RailEdge.Right) 60.dp else 0.dp) + insets.calculateRightPadding(dir), modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(bottom = if (dev.segually.websim.ui.screens.DesktopDock.railEdge == dev.segually.websim.ui.screens.RailEdge.Bottom) 60.dp else 0.dp))
            else dev.segually.websim.ui.screens.ToastHost(services, mobile = true, rightOffset = 0.dp, modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter).padding(bottom = 56.dp + insets.calculateBottomPadding()))
        }

        val signedOut = state as? AuthState.SignedOut
        LoginDialog(
            visible = showLogin,
            landscape = landscape,
            busy = signedOut?.inProgress == true,
            error = signedOut?.error,
            onDismiss = { showLogin = false },
            onProvider = { auth.startLogin(it) },
            onImport = if (auth.platform.canImportSession) ({ auth.importSession(it) }) else null,
        )
    }
}

/**
 * A full-screen page stacked over the home screens must own every touch inside it; without a pointer handler Compose
 * lets empty areas fall through to whatever is drawn underneath (taps on a project's image opened the card behind it).
 * It must NOT consume: Compose's drag and tap detection cancel when an ancestor consumed the change, which made
 * slow scrolls and taps inside these pages unreliable. A pointerInput node alone is enough to be the hit target.
 */
internal fun androidx.compose.ui.Modifier.blockInput(): androidx.compose.ui.Modifier =
    pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
