package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.BookEntity
import com.example.data.local.LuminaDatabase
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.GeminiReaderService
import com.example.data.remote.configureAppCheck
import com.example.engine.AudioExportEngine
import com.example.engine.BookExportEngine
import com.example.engine.DocumentConversionEngine
import com.example.engine.TtsAudiobookManager
import com.example.ui.AppEvent
import com.example.ui.LuminaViewModel
import com.example.ui.OptionalGoogleSignInSheet
import com.example.ui.attemptAutoSignIn
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NotesAndBookmarksScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.sheets.ExportBookSheet
import com.example.ui.signOutUser
import com.example.ui.theme.AppNavIconSet
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.LuminaLeitorTheme
import com.example.ui.theme.OuterChromeInsetsState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class AppTab(
    val label: String,
    val testTag: String
) {
    LIBRARY("Biblioteca", "tab_library"),
    READER("Leitor", "tab_reader"),
    NOTES("Notas", "tab_notes"),
    SETTINGS("Definições", "tab_settings");

    fun icon(selected: Boolean, iconSet: AppNavIconSet): ImageVector {
        val pair = when (this) {
            LIBRARY -> iconSet.library
            READER -> iconSet.reader
            NOTES -> iconSet.notes
            SETTINGS -> iconSet.settings
        }
        return if (selected) pair.selected else pair.unselected
    }
}

class MainActivity : ComponentActivity() {

    private var pendingExternalUri by mutableStateOf<Uri?>(null)
    private var pendingSharedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        configureAppCheck(this, intent)

        enableEdgeToEdge()
        parseIncomingIntent(intent)

        setContent {
            val prefsStore = remember { ReaderPreferencesStore(applicationContext) }
            val prefs by prefsStore.preferences.collectAsStateWithLifecycle(
                initialValue = ReaderPreferences()
            )
            var activeBookCoverHex by remember { mutableStateOf<String?>(null) }

            LuminaLeitorTheme(
                themeMode = prefs.themeMode,
                accentOption = prefs.accentColor,
                layoutStyle = prefs.readerLayoutStyle,
                tabPositionOverride = prefs.appTabPosition,
                iconPackOverride = prefs.appIconPack,
                activeBookCoverHex = activeBookCoverHex
            ) {
                AppContent(
                    pendingExternalUri = pendingExternalUri,
                    pendingSharedUrl = pendingSharedUrl,
                    onActiveBookCoverHexChange = { activeBookCoverHex = it },
                    onConsumeIncoming = {
                        pendingExternalUri = null
                        pendingSharedUrl = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseIncomingIntent(intent)
    }

    private fun parseIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data?.let { uri ->
                    pendingExternalUri = uri
                }
            }
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (!sharedText.isNullOrBlank() &&
                    (sharedText.contains("http://") || sharedText.contains("https://"))
                ) {
                    val urlMatch = Regex("https?://\\S+").find(sharedText)?.value
                    if (!urlMatch.isNullOrBlank()) {
                        pendingSharedUrl = urlMatch
                    }
                }
            }
        }
    }
}

@Composable
private fun AppContent(
    pendingExternalUri: Uri?,
    pendingSharedUrl: String?,
    onActiveBookCoverHexChange: (String?) -> Unit,
    onConsumeIncoming: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var showOptionalSignInSheet by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val vmKey = currentUser?.uid ?: "guest"
    key(vmKey) {
        val vm: LuminaViewModel = viewModel(
            key = vmKey,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val firestore = FirebaseFirestore.getInstance(databaseId)
                    val dao = LuminaDatabase.getInstance(app).readerDao()
                    LuminaViewModel(
                        currentUserId = currentUser?.uid,
                        dao = dao,
                        cloudSync = CloudSyncRepository(firestore),
                        prefsStore = ReaderPreferencesStore(app),
                        conversionEngine = DocumentConversionEngine(app),
                        exportEngine = BookExportEngine(app),
                        audioExportEngine = AudioExportEngine(app),
                        ttsManager = TtsAudiobookManager.getInstance(app),
                        geminiService = GeminiReaderService()
                    )
                }
            }
        )

        LuminaMainShell(
            isSignedIn = currentUser != null,
            userEmail = currentUser?.email,
            onRequestSignIn = { showOptionalSignInSheet = true },
            viewModel = vm,
            pendingExternalUri = pendingExternalUri,
            pendingSharedUrl = pendingSharedUrl,
            onActiveBookCoverHexChange = onActiveBookCoverHexChange,
            onConsumeIncoming = onConsumeIncoming
        )
    }

    if (showOptionalSignInSheet) {
        OptionalGoogleSignInSheet(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onDismiss = { showOptionalSignInSheet = false }
        )
    }
}

@Composable
private fun LuminaMainShell(
    isSignedIn: Boolean,
    userEmail: String?,
    onRequestSignIn: () -> Unit,
    viewModel: LuminaViewModel,
    pendingExternalUri: Uri?,
    pendingSharedUrl: String?,
    onActiveBookCoverHexChange: (String?) -> Unit,
    onConsumeIncoming: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val theme = LocalReaderTheme.current

    var currentTab by remember { mutableStateOf(AppTab.LIBRARY) }
    var exportSheetBook by remember { mutableStateOf<BookEntity?>(null) }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val activeBook by viewModel.activeBook.collectAsStateWithLifecycle()
    val activeChapters by viewModel.activeChapters.collectAsStateWithLifecycle()
    val activeHighlights by viewModel.activeChapterHighlights.collectAsStateWithLifecycle()
    val activeBookHighlights by viewModel.activeBookHighlights.collectAsStateWithLifecycle()
    val allHighlights by viewModel.allHighlights.collectAsStateWithLifecycle()
    val allBookmarks by viewModel.allBookmarks.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val notesAudioState by viewModel.notesAudioState.collectAsStateWithLifecycle()
    val batchDownloadState by viewModel.batchDownloadState.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val isCheckingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
    val cloudSyncError by viewModel.cloudSyncError.collectAsStateWithLifecycle()
    val smartInsightState by viewModel.smartInsightState.collectAsStateWithLifecycle()
    val smartIndexState by viewModel.smartIndexState.collectAsStateWithLifecycle()
    val translationState by viewModel.translationState.collectAsStateWithLifecycle()
    val dictionaryState by viewModel.dictionaryState.collectAsStateWithLifecycle()
    val showTranslatedChapter by viewModel.showTranslatedChapter.collectAsStateWithLifecycle()
    val bookSearchQuery by viewModel.bookSearchQuery.collectAsStateWithLifecycle()
    val bookSearchResults by viewModel.bookSearchResults.collectAsStateWithLifecycle()
    val pendingScrollRatio by viewModel.pendingScrollRatio.collectAsStateWithLifecycle()
    val geminiChatMessages by viewModel.geminiChatMessages.collectAsStateWithLifecycle()

    val resolvedCoverHex = activeBook?.coverColorHex ?: books.firstOrNull()?.coverColorHex
    LaunchedEffect(resolvedCoverHex) {
        onActiveBookCoverHexChange(resolvedCoverHex)
    }

    var hasRequestedNotifPermission by remember { mutableStateOf(false) }
    val ttsNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setTtsNotificationEnabled(true)
        }
    }
    LaunchedEffect(audioState.isPlaying, notesAudioState.isPlaying, preferences.ttsNotificationEnabled) {
        val isAnyPlaying = audioState.isPlaying || notesAudioState.isPlaying
        if (isAnyPlaying &&
            preferences.ttsNotificationEnabled &&
            !hasRequestedNotifPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                hasRequestedNotifPermission = true
                ttsNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importFile(uri)
        }
    }

    val exportEpubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCurrentBookToEpub(uri)
        }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            viewModel.exportCurrentBookToPdf(uri)
        }
    }

    LaunchedEffect(pendingExternalUri, pendingSharedUrl) {
        if (pendingExternalUri != null) {
            viewModel.importFile(pendingExternalUri)
            onConsumeIncoming()
        } else if (!pendingSharedUrl.isNullOrBlank()) {
            viewModel.importWebUrl(pendingSharedUrl)
            onConsumeIncoming()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is AppEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(event.text)
                }
                is AppEvent.LaunchIntent -> {
                    runCatching { context.startActivity(event.intent) }
                }
                is AppEvent.OpenBookInReader -> {
                    currentTab = AppTab.READER
                }
            }
        }
    }

    if (currentTab != AppTab.LIBRARY) {
        BackHandler {
            currentTab = AppTab.LIBRARY
        }
    }

    val layoutProfile = LocalLayoutProfile.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 600.dp
        val hideOuterNavWhileReading = currentTab == AppTab.READER && preferences.autoHideTabsOnRead
        val effectivePos = layoutProfile.effectiveTabPosition

        val showOuterTopBar = !hideOuterNavWhileReading && effectivePos == AppTabPosition.TOP_BAR
        val showOuterSideRail = !hideOuterNavWhileReading && (
            effectivePos == AppTabPosition.SIDE_RAIL ||
                (isWideScreen && effectivePos != AppTabPosition.TOP_BAR && effectivePos != AppTabPosition.BOTTOM_FLOATING_PILL)
            )
        val showOuterBottomBar = !hideOuterNavWhileReading && !showOuterTopBar && !showOuterSideRail
        val useFloating
