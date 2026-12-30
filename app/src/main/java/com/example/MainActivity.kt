package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.LuminaDatabase
import com.example.data.local.OfflineAudioDownloadMode
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderPreferencesStore
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.GeminiReaderService
import com.example.data.remote.configureAppCheck
import com.example.engine.AudioExportEngine
import com.example.engine.AudioExportFormat
import com.example.engine.BookExportEngine
import com.example.engine.DocumentConversionEngine
import com.example.engine.DownloadNotificationBridge
import com.example.engine.NotesExportFormat
import com.example.engine.TtsAudiobookManager
import com.example.ui.AppEvent
import com.example.ui.AppSnackbarAction
import com.example.ui.LuminaViewModel
import com.example.ui.OptionalGoogleSignInSheet
import com.example.ui.attemptAutoSignIn
import com.example.ui.components.GlowReaderBrandIcon
import com.example.ui.components.PersistentAudioMiniPlayer
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NotesAndBookmarksScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.sheets.ExportBookSheet
import com.example.ui.sheets.GoogleAccountSheet
import com.example.ui.sheets.NeuralVoiceActions
import com.example.ui.sheets.PlayerSpeechSynthesisSheet
import com.example.ui.sheets.TranslationVoiceActions
import com.example.ui.sheets.WebDavSyncDialog
import com.example.ui.requestGoogleIdToken
import com.example.ui.signOutUser
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppNavIconSet
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.LuminaLeitorTheme
import com.example.ui.theme.OuterChromeInsetsState
import com.example.ui.theme.resolveReaderTheme
import com.example.ui.theme.scaledIconSize
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AppTab(
    val label: String,
    val testTag: String,
    val shortLabel: String = label,
    val description: String = label
) {
    LIBRARY("Livros", "tab_library", "Livros", "Sua estante e importações"),
    READER("Leitor", "tab_reader", "Ler", "Leitura e audiobook"),
    LANGUAGES("Idiomas", "tab_languages", "Idiomas", "Vocabulário e prática"),
    NOTES("Notas", "tab_notes", "Notas", "Grifos e marcadores"),
    HISTORY("Agenda", "tab_history", "Agenda", "Metas, histórico e plano"),
    SETTINGS("Ajustes", "tab_settings", "Ajustes", "Temas, voz, nuvem e menu");

    fun icon(selected: Boolean, iconSet: AppNavIconSet): ImageVector {
        if (this == LANGUAGES) {
            return if (selected) Icons.Rounded.Translate else Icons.Outlined.Translate
        }
        val pair = when (this) {
            LIBRARY -> iconSet.library
            READER -> iconSet.reader
            LANGUAGES -> iconSet.notes
            NOTES -> iconSet.notes
            HISTORY -> iconSet.history
            SETTINGS -> iconSet.settings
        }
        return if (selected) pair.selected else pair.unselected
    }
}

private fun ComponentActivity.applyEdgeToEdgeSystemBars(isDark: Boolean) {
    val transparent = android.graphics.Color.TRANSPARENT
    val statusBarStyle = if (isDark) {
        SystemBarStyle.dark(transparent)
    } else {
        SystemBarStyle.light(transparent, transparent)
    }
    val navigationBarStyle = if (isDark) {
        SystemBarStyle.dark(transparent)
    } else {
        SystemBarStyle.light(transparent, transparent)
    }
    enableEdgeToEdge(
        statusBarStyle = statusBarStyle,
        navigationBarStyle = navigationBarStyle
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
    }
    runCatching {
        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = !isDark
            isAppearanceLightNavigationBars = !isDark
        }
    }
}

class MainActivity : ComponentActivity() {

    private var pendingExternalUri by mutableStateOf<Uri?>(null)
    private var pendingSharedUrl by mutableStateOf<String?>(null)
    private var pendingReminderAction by mutableStateOf<Triple<String?, Boolean, Boolean>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        runCatching { configureAppCheck(this, intent) }

        val initialPrefsStore = runCatching { ReaderPreferencesStore(applicationContext) }.getOrNull()
        val initialBootPrefs = initialPrefsStore?.readBootPreferences() ?: ReaderPreferences()
        val initialBootCoverHex = initialPrefsStore?.readLastBookCoverHex()
        val initialResolvedTheme = resolveReaderTheme(
            themeMode = initialBootPrefs.themeMode,
            accentOption = initialBootPrefs.accentColor,
            bookCoverColorHex = initialBootCoverHex
        )
        runCatching {
            window.setBackgroundDrawable(ColorDrawable(initialResolvedTheme.background.toArgb()))
        }
        applyEdgeToEdgeSystemBars(initialResolvedTheme.isDark)

        runCatching { parseIncomingIntent(intent) }

        setContent {
            val prefsStore = remember(applicationContext) { initialPrefsStore }
            val bootPrefs = remember { initialBootPrefs }
            val loadedPrefs by (prefsStore?.preferences?.collectAsStateWithLifecycle(
                initialValue = null
            ) ?: remember { mutableStateOf<ReaderPreferences?>(null) })
            val prefs = loadedPrefs ?: bootPrefs
            var activeBookCoverHex by remember { mutableStateOf(initialBootCoverHex) }

            val activeResolvedTheme = remember(prefs.themeMode, prefs.accentColor, activeBookCoverHex) {
                resolveReaderTheme(
                    themeMode = prefs.themeMode,
                    accentOption = prefs.accentColor,
                    bookCoverColorHex = activeBookCoverHex
                )
            }
            LaunchedEffect(activeResolvedTheme.background, activeResolvedTheme.isDark) {
                runCatching {
                    window.setBackgroundDrawable(ColorDrawable(activeResolvedTheme.background.toArgb()))
                }
                applyEdgeToEdgeSystemBars(activeResolvedTheme.isDark)
            }

            LuminaLeitorTheme(
                themeMode = prefs.themeMode,
                accentOption = prefs.accentColor,
                layoutStyle = prefs.readerLayoutStyle,
                tabPositionOverride = prefs.appTabPosition,
                iconPackOverride = prefs.appIconPack,
                playerStyleOverride = prefs.playerVisualStyle,
                uiFontOption = prefs.uiFontOption,
                uiFontScale = prefs.uiFontScale,
                uiIconScale = prefs.uiIconScale,
                activeBookCoverHex = activeBookCoverHex
            ) {
                if (prefsStore != null) {
                    AppContent(
                        prefsStore = prefsStore,
                        bootPrefs = bootPrefs,
                        pendingExternalUri = pendingExternalUri,
                        pendingSharedUrl = pendingSharedUrl,
                        pendingReminderAction = pendingReminderAction,
                        onActiveBookCoverHexChange = {
                            activeBookCoverHex = it
                            prefsStore.saveLastBookCoverHex(it)
                        },
                        onConsumeIncoming = {
                            pendingExternalUri = null
                            pendingSharedUrl = null
                            pendingReminderAction = null
                        }
                    )
                } else {
                    StartupErrorFallback(
                        message = "Não foi possível inicializar as preferências do aplicativo."
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runCatching { parseIncomingIntent(intent) }
    }

    private fun parseIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val fromReminderBook = intent.getStringExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_BOOK_ID)
        val fromReminderAudio = intent.getBooleanExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_AUTO_AUDIO, false)
        val fromReminderAgenda = intent.getBooleanExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_OPEN_AGENDA, false)
        if (!fromReminderBook.isNullOrBlank() || fromReminderAudio || fromReminderAgenda) {
            pendingReminderAction = Triple(fromReminderBook, fromReminderAudio, fromReminderAgenda)
            intent.removeExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_BOOK_ID)
            intent.removeExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_AUTO_AUDIO)
            intent.removeExtra(com.example.engine.ReadingReminderReceiver.EXTRA_FROM_REMINDER_OPEN_AGENDA)
            return
        }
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
private fun StartupErrorFallback(message: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Falha ao iniciar o leitor",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

@Composable
private fun AppContent(
    prefsStore: ReaderPreferencesStore,
    bootPrefs: ReaderPreferences,
    pendingExternalUri: Uri?,
    pendingSharedUrl: String?,
    pendingReminderAction: Triple<String?, Boolean, Boolean>?,
    onActiveBookCoverHexChange: (String?) -> Unit,
    onConsumeIncoming: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }
    val firebaseAuth = remember(context) {
        runCatching {
            val appCtx = context.applicationContext
            if (com.google.firebase.FirebaseApp.getApps(appCtx).isEmpty()) {
                com.google.firebase.FirebaseApp.initializeApp(appCtx)
            }
            Firebase.auth
        }.getOrNull()
    }

    var currentUser by remember { mutableStateOf(runCatching { firebaseAuth?.currentUser }.getOrNull()) }
    var showOptionalSignInSheet by remember { mutableStateOf(false) }

    DisposableEffect(firebaseAuth) {
        val auth = firebaseAuth ?: return@DisposableEffect onDispose {}
        val listener = FirebaseAuth.AuthStateListener { updatedAuth ->
            currentUser = runCatching { updatedAuth.currentUser }.getOrNull()
        }
        runCatching { auth.addAuthStateListener(listener) }
        onDispose { runCatching { auth.removeAuthStateListener(listener) } }
    }

    LaunchedEffect(firebaseAuth, credentialManager) {
        if (LuminaApplication.isSafeStartupMode) return@LaunchedEffect
        val cm = credentialManager ?: return@LaunchedEffect
        if (firebaseAuth != null) {
            runCatching {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = cm,
                    onAuthSuccess = { currentUser = runCatching { firebaseAuth.currentUser }.getOrNull() },
                    onUnauthenticated = {},
                    scope = scope
                )
            }
        }
    }

    val vmKey = currentUser?.uid ?: "guest"
    val userIdForVm = currentUser?.uid

    val vm: LuminaViewModel = key(vmKey) {
        viewModel<LuminaViewModel>(
            key = vmKey,
            factory = viewModelFactory {
                initializer {
                    val app = checkNotNull(this[APPLICATION_KEY]) {
                        "APPLICATION_KEY missing from CreationExtras"
                    }
                    val databaseId = runCatching {
                        app.getString(R.string.firestore_database_id)
                    }.getOrNull().orEmpty()
                    val firestore = runCatching {
                        if (com.google.firebase.FirebaseApp.getApps(app).isEmpty()) {
                            com.google.firebase.FirebaseApp.initializeApp(app)
                        }
                        if (databaseId.isNotBlank()) {
                            FirebaseFirestore.getInstance(databaseId)
                        } else {
                            null
                        }
                    }.getOrNull()
                    val dao = LuminaDatabase.getInstance(app).readerDao()
                    LuminaViewModel(
                        currentUserId = userIdForVm,
                        dao = dao,
                        cloudSync = CloudSyncRepository(
                            db = firestore,
                            auth = firebaseAuth,
                            databaseId = databaseId.takeIf { it.isNotBlank() }
                        ),
                        prefsStore = prefsStore,
                        conversionEngine = DocumentConversionEngine(app),
                        exportEngine = BookExportEngine(app),
                        audioExportEngine = AudioExportEngine(app),
                        ttsManager = TtsAudiobookManager.getInstance(app),
                        geminiService = GeminiReaderService()
                    )
                }
            }
        )
    }

    LuminaMainShell(
        isSignedIn = currentUser != null,
        userDisplayName = currentUser?.displayName,
        userEmail = currentUser?.email,
        userPhotoUrl = currentUser?.photoUrl?.toString(),
        bootPrefs = bootPrefs,
        onRequestSignIn = { showOptionalSignInSheet = true },
        viewModel = vm,
        pendingExternalUri = pendingExternalUri,
        pendingSharedUrl = pendingSharedUrl,
        pendingReminderAction = pendingReminderAction,
        onActiveBookCoverHexChange = onActiveBookCoverHexChange,
        onConsumeIncoming = onConsumeIncoming
    )

    if (showOptionalSignInSheet) {
        OptionalGoogleSignInSheet(
            onAuthSuccess = { currentUser = runCatching { firebaseAuth?.currentUser }.getOrNull() },
            onDismiss = { showOptionalSignInSheet = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LuminaMainShell(
    isSignedIn: Boolean,
    userDisplayName: String?,
    userEmail: String?,
    userPhotoUrl: String?,
    bootPrefs: ReaderPreferences,
    onRequestSignIn: () -> Unit,
    viewModel: LuminaViewModel,
    pendingExternalUri: Uri?,
    pendingSharedUrl: String?,
    pendingReminderAction: Triple<String?, Boolean, Boolean>?,
    onActiveBookCoverHexChange: (String?) -> Unit,
    onConsumeIncoming: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { runCatching { CredentialManager.create(context) }.getOrNull() }
    val snackbarHostState = remember { SnackbarHostState() }
    val theme = LocalReaderTheme.current

    val hasIncomingOverride = pendingExternalUri != null ||
        !pendingSharedUrl.isNullOrBlank() ||
        pendingReminderAction != null
    val initialRestoredTab = remember {
        if (!hasIncomingOverride && bootPrefs.rememberLastLocation) {
            AppTab.entries.firstOrNull { it.name == bootPrefs.lastAppTab } ?: AppTab.LIBRARY
        } else {
            AppTab.LIBRARY
        }
    }
    var currentTab by remember { mutableStateOf(initialRestoredTab) }
    var lastLocationRestored by remember {
        mutableStateOf(
            hasIncomingOverride ||
                !bootPrefs.rememberLastLocation ||
                bootPrefs.lastAppTab != AppTab.READER.name ||
                bootPrefs.lastBookId.isNullOrBlank()
        )
    }
    var exportSheetBook by remember { mutableStateOf<BookEntity?>(null) }
    var showAccountSheet by remember { mutableStateOf(false) }
    var showWebDavDialog by remember { mutableStateOf(false) }
    val webDavState by viewModel.webDavState.collectAsStateWithLifecycle()

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val isBooksLoaded by viewModel.isBooksLoaded.collectAsStateWithLifecycle()
    val activeBook by viewModel.activeBook.collectAsStateWithLifecycle()
    val activeChapters by viewModel.activeChapters.collectAsStateWithLifecycle()
    val activeHighlights by viewModel.activeChapterHighlights.collectAsStateWithLifecycle()
    val activeBookHighlights by viewModel.activeBookHighlights.collectAsStateWithLifecycle()
    val allHighlights by viewModel.allHighlights.collectAsStateWithLifecycle()
    val allBookmarks by viewModel.allBookmarks.collectAsStateWithLifecycle()
    val allVocabCards by viewModel.allVocabCards.collectAsStateWithLifecycle()
    val grammarExplanationState by viewModel.grammarExplanationState.collectAsStateWithLifecycle()
    val readingSessions by viewModel.readingSessions.collectAsStateWithLifecycle()
    val bookReadingMetaList by viewModel.bookReadingMetaList.collectAsStateWithLifecycle()
    val readingReminders by viewModel.readingReminders.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val neuralEngineState by viewModel.neuralEngineState.collectAsStateWithLifecycle()
    val neuralActions = remember(neuralEngineState) {
        NeuralVoiceActions(
            neuralState = neuralEngineState,
            onSelectNeuralNarrationVoice = { viewModel.setNeuralNarrationVoice(it) },
            onSelectNeuralDialogueVoice = { viewModel.setNeuralDialogueVoice(it) },
            onDownloadParadeePack = { viewModel.downloadParadeePack(it) },
            onDeleteParadeePack = { viewModel.deleteParadeePack(it) },
            onDownloadPhononBase = { viewModel.downloadPhononBaseModel() },
            onDeletePhononBase = { viewModel.deletePhononBaseModel() },
            onSavePhononHfToken = { viewModel.savePhononHfToken(it) },
            onImportPhononFiles = { viewModel.importPhononModelFiles(it) },
            onDownloadKittenBase = { viewModel.downloadKittenBaseModel() },
            onDeleteKittenBase = { viewModel.deleteKittenBaseModel() },
            onDownloadNeuralVoice = { viewModel.downloadNeuralVoice(it) },
            onDeleteNeuralVoice = { viewModel.deleteNeuralVoice(it) },
            onPreviewNeuralVoice = { id, name -> viewModel.previewNeuralVoice(id, name) },
            onPauseActiveDownload = { viewModel.pauseNeuralDownload() },
            onDiscardPartialDownload = { viewModel.discardPartialNeuralDownload(it) }
        )
    }
    val translationActions = remember(neuralEngineState.downloadedVoiceIds) {
        TranslationVoiceActions(
            onAutoVoiceChange = viewModel::setBilingualAutoVoice,
            onDialogueVoiceEnabledChange = viewModel::setTranslatedDialogueVoiceEnabled,
            onSelectMsVoice = viewModel::setTranslatedMsVoice,
            onSelectAndroidVoice = viewModel::setTranslatedAndroidVoice,
            onSelectNeuralVoice = viewModel::setTranslatedNeuralVoice,
            onSelectMsDialogueVoice = viewModel::setTranslatedMsDialogueVoice,
            onSelectAndroidDialogueVoice = viewModel::setTranslatedAndroidDialogueVoice,
            onSelectNeuralDialogueVoice = viewModel::setTranslatedNeuralDialogueVoice,
            onRefreshMsVoices = viewModel::refreshMicrosoftVoices,
            onPreviewMsVoice = viewModel::previewMsVoice,
            onPreviewNeuralVoice = viewModel::previewNeuralVoice,
            onPreviewTranslationVoice = { viewModel.previewTranslationVoice(false) },
            onPreviewTranslationDialogueVoice = { viewModel.previewTranslationVoice(true) },
            readyNeuralVoiceIds = neuralEngineState.downloadedVoiceIds
        )
    }
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()
    val notesAudioState by viewModel.notesAudioState.collectAsStateWithLifecycle()
    val batchDownloadState by viewModel.batchDownloadState.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val isLoadingChapters by viewModel.isLoadingChapters.collectAsStateWithLifecycle()
    val webImportProgress by viewModel.webImportProgress.collectAsStateWithLifecycle()
    val webImportStageText by viewModel.webImportStageText.collectAsStateWithLifecycle()
    val lastAddedBookEvent by viewModel.lastAddedBookEvent.collectAsStateWithLifecycle()
    val isCheckingUpdates by viewModel.isCheckingUpdates.collectAsStateWithLifecycle()
    val cloudSyncError by viewModel.cloudSyncError.collectAsStateWithLifecycle()
    val isCloudSyncing by viewModel.isCloudSyncing.collectAsStateWithLifecycle()
    val pendingSettingsConflict by viewModel.pendingSettingsConflict.collectAsStateWithLifecycle()
    var dismissedConflictTs by remember { mutableStateOf<Long?>(null) }
    val isDeletingAccount by viewModel.isDeletingAccount.collectAsStateWithLifecycle()
    val smartInsightState by viewModel.smartInsightState.collectAsStateWithLifecycle()
    val smartIndexState by viewModel.smartIndexState.collectAsStateWithLifecycle()
    val translationState by viewModel.translationState.collectAsStateWithLifecycle()
    val dictionaryState by viewModel.dictionaryState.collectAsStateWithLifecycle()
    val showTranslatedChapter by viewModel.showTranslatedChapter.collectAsStateWithLifecycle()
    val bookSearchQuery by viewModel.bookSearchQuery.collectAsStateWithLifecycle()
    val bookSearchResults by viewModel.bookSearchResults.collectAsStateWithLifecycle()
    val pendingScrollRatio by viewModel.pendingScrollRatio.collectAsStateWithLifecycle()
    val pendingScrollTarget by viewModel.pendingScrollTarget.collectAsStateWithLifecycle()
    val geminiChatMessages by viewModel.geminiChatMessages.collectAsStateWithLifecycle()
    val isConvertingPdfToEpub by viewModel.isConvertingPdfToEpub.collectAsStateWithLifecycle()
    val isRepairingReflow by viewModel.isRepairingReflow.collectAsStateWithLifecycle()
    val describingMediaId by viewModel.describingMediaId.collectAsStateWithLifecycle()
    val aiTestState by viewModel.aiTestState.collectAsStateWithLifecycle()
    val pendingPdfModeChoiceBookId by viewModel.pendingPdfModeChoiceBookId.collectAsStateWithLifecycle()

    val resolvedCoverHex = activeBook?.coverColorHex ?: books.firstOrNull()?.coverColorHex
    LaunchedEffect(resolvedCoverHex) {
        if (!resolvedCoverHex.isNullOrBlank()) {
            onActiveBookCoverHexChange(resolvedCoverHex)
        }
    }

    LaunchedEffect(books, lastLocationRestored) {
        if (!lastLocationRestored) {
            val targetBookId = bootPrefs.lastBookId
            if (!targetBookId.isNullOrBlank()) {
                val exists = books.any { it.id == targetBookId }
                if (exists) {
                    viewModel.openBook(targetBookId)
                    currentTab = AppTab.READER
                    lastLocationRestored = true
                } else if (books.isNotEmpty()) {
                    currentTab = AppTab.LIBRARY
                    lastLocationRestored = true
                }
            } else {
                lastLocationRestored = true
            }
        }
    }

    LaunchedEffect(currentTab, activeBook?.id, lastLocationRestored) {
        if (lastLocationRestored) {
            viewModel.saveLastAppLocation(currentTab.name, activeBook?.id)
        }
    }

    val preloadProgress by DownloadNotificationBridge.preloadProgress.collectAsStateWithLifecycle()
    var hasRequestedNotifPermission by remember { mutableStateOf(false) }
    val ttsNotifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.refreshNotificationsAfterPermissionGranted()
        }
    }
    val requestNotifPermissionIfNeeded: (Boolean) -> Unit = { forcePrompt ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (forcePrompt || !hasRequestedNotifPermission)
        ) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                hasRequestedNotifPermission = true
                runCatching {
                    ttsNotifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
    LaunchedEffect(
        audioState.isPlaying,
        notesAudioState.isPlaying,
        preferences.ttsNotificationEnabled,
        neuralEngineState.activeDownloadId,
        batchDownloadState.isDownloading,
        isImporting,
        preloadProgress != null
    ) {
        val isAnyPlaying = audioState.isPlaying || notesAudioState.isPlaying
        val isAnyDownload = neuralEngineState.activeDownloadId != null ||
            batchDownloadState.isDownloading ||
            isImporting ||
            preloadProgress != null
        val needsNotif = (isAnyPlaying && preferences.ttsNotificationEnabled) || isAnyDownload
        if (needsNotif) {
            requestNotifPermissionIfNeeded(false)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFiles(uris)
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

    val exportLocalBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportLocalBackupToUri(uri)
        }
    }

    val importLocalBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importLocalBackupFromUri(uri)
        }
    }

    var pendingTextExportBookId by remember { mutableStateOf<String?>(null) }
    val exportBookMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val bookId = pendingTextExportBookId
        pendingTextExportBookId = null
        if (uri != null) {
            viewModel.exportCurrentBookCombinedText(
                format = com.example.engine.EpisodeExportFormat.MARKDOWN,
                destinationUri = uri,
                bookId = bookId
            )
        }
    }
    val exportBookTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val bookId = pendingTextExportBookId
        pendingTextExportBookId = null
        if (uri != null) {
            viewModel.exportCurrentBookCombinedText(
                format = com.example.engine.EpisodeExportFormat.TXT,
                destinationUri = uri,
                bookId = bookId
            )
        }
    }

    var pendingEpisodeFolderRequest by remember {
        mutableStateOf<Pair<com.example.engine.EpisodeExportFormat, String?>?>(null)
    }
    val exportEpisodesTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        val pending = pendingEpisodeFolderRequest
        pendingEpisodeFolderRequest = null
        if (treeUri != null && pending != null) {
            viewModel.exportAllEpisodesToTreeUri(
                format = pending.first,
                treeUri = treeUri,
                bookId = pending.second
            )
        }
    }

    var pendingAudioExportIndices by remember { mutableStateOf<List<Int>>(emptyList()) }
    var pendingAudioExportMode by remember { mutableStateOf(OfflineAudioDownloadMode.ORIGINAL) }

    val exportM4aLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/mp4")
    ) { uri ->
        if (uri != null && pendingAudioExportIndices.isNotEmpty()) {
            viewModel.exportAudioChaptersToUri(
                chapterIndices = pendingAudioExportIndices,
                format = AudioExportFormat.M4A,
                destinationUri = uri,
                downloadMode = pendingAudioExportMode
            )
        }
        pendingAudioExportIndices = emptyList()
        pendingAudioExportMode = OfflineAudioDownloadMode.ORIGINAL
    }

    val exportMp3Launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("audio/mpeg")
    ) { uri ->
        if (uri != null && pendingAudioExportIndices.isNotEmpty()) {
            viewModel.exportAudioChaptersToUri(
                chapterIndices = pendingAudioExportIndices,
                format = AudioExportFormat.MP3,
                destinationUri = uri,
                downloadMode = pendingAudioExportMode
            )
        }
        pendingAudioExportIndices = emptyList()
        pendingAudioExportMode = OfflineAudioDownloadMode.ORIGINAL
    }

    val exportM4aTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null && pendingAudioExportIndices.isNotEmpty()) {
            viewModel.exportAudioChaptersToTreeUri(
                chapterIndices = pendingAudioExportIndices,
                format = AudioExportFormat.M4A,
                treeUri = treeUri,
                downloadMode = pendingAudioExportMode
            )
        }
        pendingAudioExportIndices = emptyList()
        pendingAudioExportMode = OfflineAudioDownloadMode.ORIGINAL
    }

    val exportMp3TreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null && pendingAudioExportIndices.isNotEmpty()) {
            viewModel.exportAudioChaptersToTreeUri(
                chapterIndices = pendingAudioExportIndices,
                format = AudioExportFormat.MP3,
                treeUri = treeUri,
                downloadMode = pendingAudioExportMode
            )
        }
        pendingAudioExportIndices = emptyList()
        pendingAudioExportMode = OfflineAudioDownloadMode.ORIGINAL
    }

    var pendingNotesExport by remember {
        mutableStateOf<Triple<List<HighlightEntity>, List<BookmarkEntity>, NotesExportFormat>?>(null)
    }

    val exportVocabAnkiLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/tab-separated-values")
    ) { uri ->
        if (uri != null) viewModel.exportVocabToUri(uri, asAnkiTsv = true)
    }
    val exportVocabCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) viewModel.exportVocabToUri(uri, asAnkiTsv = false)
    }

    val handleNotesExportUri: (Uri?) -> Unit = { uri ->
        val pending = pendingNotesExport
        pendingNotesExport = null
        if (uri != null && pending != null) {
            viewModel.exportNotesAndBookmarks(
                highlights = pending.first,
                bookmarks = pending.second,
                format = pending.third,
                destinationUri = uri
            )
        }
    }

    val exportNotesPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
        onResult = handleNotesExportUri
    )
    val exportNotesEpubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip"),
        onResult = handleNotesExportUri
    )
    val exportNotesMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
        onResult = handleNotesExportUri
    )
    val exportNotesTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
        onResult = handleNotesExportUri
    )

    val triggerNotesExport: (List<HighlightEntity>, List<BookmarkEntity>, NotesExportFormat) -> Unit =
        { hls, bms, fmt ->
            if (hls.isNotEmpty() || bms.isNotEmpty()) {
                pendingNotesExport = Triple(hls, bms, fmt)
                val baseName = when {
                    hls.size == 1 && bms.isEmpty() -> {
                        val bookPart = hls.first().bookTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(32).trim()
                        val chPart = hls.first().chapterTitle.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(28).trim()
                        "${bookPart}_${chPart}_nota".trim('_').ifBlank { "nota_glowreader" }
                    }
                    bms.size == 1 && hls.isEmpty() -> {
                        val tPart = bms.first().title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(40).trim()
                        "${tPart}_marcacao".trim('_').ifBlank { "marcacao_glowreader" }
                    }
                    else -> "notas_e_marcacoes_glowreader"
                }
                val fileName = "$baseName.${fmt.extension}"
                when (fmt) {
                    NotesExportFormat.PDF -> exportNotesPdfLauncher.launch(fileName)
                    NotesExportFormat.EPUB -> exportNotesEpubLauncher.launch(fileName)
                    NotesExportFormat.MARKDOWN -> exportNotesMarkdownLauncher.launch(fileName)
                    NotesExportFormat.TXT -> exportNotesTxtLauncher.launch(fileName)
                }
            }
        }

    val triggerAudioExportWithMode: (List<Int>, AudioExportFormat, String?, OfflineAudioDownloadMode) -> Unit = { indices, format, bookTitle, mode ->
        val safeIndices = indices.ifEmpty { activeChapters.map { it.chapterIndex } }
        if (safeIndices.isNotEmpty()) {
            pendingAudioExportIndices = safeIndices
            pendingAudioExportMode = mode
            val cleanBook = (bookTitle ?: "livro")
                .replace(Regex("[\\\\/:*?\"<>|]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(45)
                .ifBlank { "livro" }
            val modeTag = if (mode == OfflineAudioDownloadMode.ORIGINAL) "" else mode.fileSuffix
            val filename = if (safeIndices.size == 1) {
                val chTitle = activeChapters.firstOrNull { it.chapterIndex == safeIndices.first() }?.title
                    ?.replace(Regex("[\\\\/:*?\"<>|]"), " ")
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    ?.take(60)
                    ?: "Capítulo ${safeIndices.first() + 1}"
                "$cleanBook - $chTitle$modeTag.${format.extension}"
            } else {
                "${cleanBook}_audio$modeTag.${format.extension}"
            }
            when (format) {
                AudioExportFormat.M4A -> exportM4aLauncher.launch(filename)
                AudioExportFormat.MP3 -> exportMp3Launcher.launch(filename)
            }
        }
    }

    val triggerAudioExport: (List<Int>, AudioExportFormat, String?) -> Unit = { indices, format, bookTitle ->
        triggerAudioExportWithMode(indices, format, bookTitle, OfflineAudioDownloadMode.ORIGINAL)
    }

    val triggerAudioExportToFolderWithMode: (List<Int>, AudioExportFormat, OfflineAudioDownloadMode) -> Unit = { indices, format, mode ->
        val safeIndices = indices.ifEmpty { activeChapters.map { it.chapterIndex } }
        if (safeIndices.isNotEmpty()) {
            pendingAudioExportIndices = safeIndices
            pendingAudioExportMode = mode
            when (format) {
                AudioExportFormat.M4A -> exportM4aTreeLauncher.launch(null)
                AudioExportFormat.MP3 -> exportMp3TreeLauncher.launch(null)
            }
        }
    }

    val triggerAudioExportToFolder: (List<Int>, AudioExportFormat) -> Unit = { indices, format ->
        triggerAudioExportToFolderWithMode(indices, format, OfflineAudioDownloadMode.ORIGINAL)
    }

    LaunchedEffect(pendingExternalUri, pendingSharedUrl, pendingReminderAction) {
        if (pendingReminderAction != null) {
            val (bookId, autoAudio, openAgenda) = pendingReminderAction
            if (openAgenda && bookId.isNullOrBlank() && !autoAudio) {
                currentTab = AppTab.HISTORY
            } else {
                viewModel.handleReminderLaunch(bookId, autoAudio)
            }
            onConsumeIncoming()
        } else if (pendingExternalUri != null) {
            viewModel.importFile(pendingExternalUri)
            onConsumeIncoming()
        } else if (!pendingSharedUrl.isNullOrBlank()) {
            viewModel.importWebUrl(pendingSharedUrl)
            onConsumeIncoming()
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, currentTab) {
        viewModel.setReaderForegroundActive(currentTab == AppTab.READER)
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    viewModel.setReaderForegroundActive(currentTab == AppTab.READER)
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    viewModel.setReaderForegroundActive(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setReaderForegroundActive(false)
        }
    }

    LaunchedEffect(viewModel) {
        var activeSnackbarJob: kotlinx.coroutines.Job? = null
        viewModel.events.collect { event ->
            when (event) {
                is AppEvent.ShowMessage -> {
                    activeSnackbarJob?.cancel()
                    snackbarHostState.currentSnackbarData?.dismiss()
                    activeSnackbarJob = launch {
                        val res = snackbarHostState.showSnackbar(
                            message = event.text,
                            actionLabel = event.actionLabel,
                            withDismissAction = event.actionLabel != null,
                            duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            when (event.action) {
                                AppSnackbarAction.UNDO_READER_TEXT_EDIT -> viewModel.undoLastReaderTextEdit()
                                null -> Unit
                            }
                        }
                    }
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

    LaunchedEffect(Unit) {
        delay(1800L)
        LuminaApplication.markStartupHealthy(context)
        val summary = LuminaApplication.recentCrashSummary
        if (LuminaApplication.isSafeStartupMode) {
            LuminaApplication.clearRecentCrashSummary(context)
            snackbarHostState.showSnackbar(
                "Modo de recuperação ativado após falha anterior."
            )
        } else if (!summary.isNullOrBlank()) {
            LuminaApplication.clearRecentCrashSummary(context)
        }
    }

    var isAudiobookFullscreen by remember { mutableStateOf(false) }
    var isTtsFocusLockActive by remember { mutableStateOf(false) }
    LaunchedEffect(currentTab, activeBook?.id) {
        if (currentTab != AppTab.READER || activeBook == null) {
            isTtsFocusLockActive = false
        }
    }
    val shouldKeepScreenOnForReading = preferences.keepScreenOnWhileReading &&
        currentTab == AppTab.READER &&
        activeBook != null
    DisposableEffect(context, shouldKeepScreenOnForReading, isTtsFocusLockActive) {
        var ctx: Context = context
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        val window = (ctx as? android.app.Activity)?.window
        if (shouldKeepScreenOnForReading) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else if (!isTtsFocusLockActive) {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (!isTtsFocusLockActive) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    val hasActiveNotesMini = notesAudioState.isActive && !audioState.isPlaying
    val hasActiveBookMini = !hasActiveNotesMini && (
        audioState.isPlaying ||
            (!audioState.activeChapterId.isNullOrBlank() &&
                (audioState.totalSegments > 0 || audioState.isOfflineAudioMode))
        )
    val hasActiveMiniPlayer = hasActiveNotesMini || hasActiveBookMini
    var miniPlayerDismissed by remember { mutableStateOf(false) }
    var showNotesVoiceSynthesisSheet by remember { mutableStateOf(false) }
    val appVoiceSignature = rememberCurrentVoiceSignature(preferences, audioState, viewModel)

    LaunchedEffect(audioState.isPlaying, notesAudioState.isPlaying, audioState.activeChapterId) {
        if (audioState.isPlaying || notesAudioState.isPlaying) {
            miniPlayerDismissed = false
        }
    }

    LaunchedEffect(currentTab, preferences.audiobookPlayerMode) {
        if (currentTab != AppTab.READER || !preferences.audiobookPlayerMode) {
            isAudiobookFullscreen = false
        }
    }

    val layoutProfile = LocalLayoutProfile.current
    val effectiveMenuStyle = layoutProfile.effectiveTabPosition
    var isAppMenuOpen by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

    LaunchedEffect(effectiveMenuStyle) {
        if (effectiveMenuStyle == AppTabPosition.SIDE_DRAWER && isAppMenuOpen) {
            isAppMenuOpen = false
        } else if (effectiveMenuStyle != AppTabPosition.SIDE_DRAWER && drawerState.isOpen) {
            drawerState.close()
        }
    }

    val openAppMenu: () -> Unit = {
        if (effectiveMenuStyle == AppTabPosition.SIDE_DRAWER) {
            scope.launch { drawerState.open() }
        } else {
            isAppMenuOpen = true
        }
    }
    val closeAppMenu: () -> Unit = {
        isAppMenuOpen = false
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }
    }
    val selectTabFromMenu: (AppTab) -> Unit = { tab ->
        closeAppMenu()
        currentTab = tab
    }

    if (drawerState.isOpen) {
        BackHandler { scope.launch { drawerState.close() } }
    } else if (isAppMenuOpen) {
        BackHandler { isAppMenuOpen = false }
    } else if (currentTab != AppTab.LIBRARY) {
        BackHandler {
            currentTab = AppTab.LIBRARY
        }
    }

    val isAudiobookFullActive = currentTab == AppTab.READER &&
        preferences.audiobookPlayerMode &&
        isAudiobookFullscreen
    val showMiniPlayerOutsideReader = currentTab != AppTab.READER &&
        preferences.showMiniPlayerOutsideReader &&
        hasActiveMiniPlayer &&
        !miniPlayerDismissed
    val chromeInsetsState = remember(showMiniPlayerOutsideReader) {
        OuterChromeInsetsState(
            hasOuterTopBar = false,
            hasOuterBottomBar = showMiniPlayerOutsideReader,
            hasOuterSideRail = false
        )
    }

    val mainShellContent: @Composable () -> Unit = {
        CompositionLocalProvider(LocalOuterChromeInsets provides chromeInsetsState) {
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    containerColor = Color.Transparent,
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.navigationBarsPadding()
                        )
                    },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0)
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (currentTab) {
                                AppTab.LIBRARY -> {
                                    LibraryTabHost(
                                        books = books,
                                        isBooksLoaded = isBooksLoaded,
                                        preferences = preferences,
                                        isImporting = isImporting,
                                        webImportProgress = webImportProgress,
                                        webImportStageText = webImportStageText,
                                        lastAddedBookEvent = lastAddedBookEvent,
                                        isCheckingUpdates = isCheckingUpdates,
                                        isSignedIn = isSignedIn,
                                        cloudSyncError = cloudSyncError,
                                        onRequestSignIn = onRequestSignIn,
                                        onOpenAccountSheet = { showAccountSheet = true },
                                        viewModel = viewModel,
                                        onImportFileClick = {
                                            openDocumentLauncher.launch(
                                                arrayOf(
                                                    "application/epub+zip",
                                                    "application/pdf",
                                                    "application/x-mobipocket-ebook",
                                                    "application/x-fictionbook+xml",
                                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                    "application/vnd.oasis.opendocument.text",
                                                    "application/rtf",
                                                    "text/rtf",
                                                    "text/html",
                                                    "application/xhtml+xml",
                                                    "text/markdown",
                                                    "application/vnd.comicbook+zip",
                                                    "application/x-cbz",
                                                    "application/zip",
                                                    "text/plain",
                                                    "application/octet-stream"
                                                )
                                            )
                                        },
                                        onOpenExportSheet = { book ->
                                            viewModel.openBook(book.id)
                                            exportSheetBook = book
                                        },
                                        onOpenAppMenu = openAppMenu
                                    )
                                }

                                AppTab.READER -> {
                                    ReaderTabHost(
                                        book = activeBook,
                                        chapters = activeChapters,
                                        highlights = activeHighlights,
                                        allBookHighlights = activeBookHighlights,
                                        preferences = preferences,
                                        audioState = audioState,
                                        neuralVoiceActions = neuralActions,
                                        translationVoiceActions = translationActions,
                                        sleepTimerState = sleepTimerState,
                                        notesAudioState = notesAudioState,
                                        batchDownloadState = batchDownloadState,
                                        smartInsightState = smartInsightState,
                                        smartIndexState = smartIndexState,
                                        translationState = translationState,
                                        dictionaryState = dictionaryState,
                                        showTranslatedChapter = showTranslatedChapter,
                                        isImporting = isImporting,
                                        isLoadingChapters = isLoadingChapters,
                                        isCheckingUpdates = isCheckingUpdates,
                                        isConvertingPdfToEpub = isConvertingPdfToEpub,
                                        isRepairingReflow = isRepairingReflow,
                                        describingMediaId = describingMediaId,
                                        bookSearchQuery = bookSearchQuery,
                                        bookSearchResults = bookSearchResults,
                                        pendingScrollRatio = pendingScrollRatio,
                                        pendingScrollTarget = pendingScrollTarget,
                                        geminiChatMessages = geminiChatMessages,
                                        isAudiobookFullscreen = isAudiobookFullscreen,
                                        isTtsFocusLockActive = isTtsFocusLockActive,
                                        hasOuterBottomBar = showMiniPlayerOutsideReader,
                                        viewModel = viewModel,
                                        onAudiobookFullscreenChange = { isAudiobookFullscreen = it },
                                        onEnterTtsFocusLock = { isTtsFocusLockActive = true },
                                        onExportChaptersAudio = { indices, format ->
                                            triggerAudioExport(indices, format, activeBook?.title)
                                        },
                                        onExportChaptersAudioWithMode = { indices, format, mode ->
                                            triggerAudioExportWithMode(indices, format, activeBook?.title, mode)
                                        },
                                        onExportChaptersAudioToFolder = { indices, format ->
                                            triggerAudioExportToFolder(indices, format)
                                        },
                                        onExportChaptersAudioToFolderWithMode = { indices, format, mode ->
                                            triggerAudioExportToFolderWithMode(indices, format, mode)
                                        },
                                        onOpenAiSettings = { currentTab = AppTab.SETTINGS },
                                        onExportEpub = {
                                            val title = (activeBook?.title ?: "livro").replace(" ", "_")
                                            exportEpubLauncher.launch("$title.epub")
                                        },
                                        onExportPdf = {
                                            val title = (activeBook?.title ?: "livro").replace(" ", "_")
                                            exportPdfLauncher.launch("$title.pdf")
                                        },
                                        onExportMarkdown = {
                                            val title = com.example.engine.BookExportEngine.sanitizeEpisodeFileName(
                                                activeBook?.title ?: "livro"
                                            ).ifBlank { "livro" }
                                            pendingTextExportBookId = activeBook?.id
                                            exportBookMarkdownLauncher.launch("$title.md")
                                        },
                                        onExportTxt = {
                                            val title = com.example.engine.BookExportEngine.sanitizeEpisodeFileName(
                                                activeBook?.title ?: "livro"
                                            ).ifBlank { "livro" }
                                            pendingTextExportBookId = activeBook?.id
                                            exportBookTxtLauncher.launch("$title.txt")
                                        },
                                        onExportAllEpisodesToFolder = { format ->
                                            pendingEpisodeFolderRequest = format to activeBook?.id
                                            exportEpisodesTreeLauncher.launch(null)
                                        },
                                        onRequestNotifPermission = { requestNotifPermissionIfNeeded(true) },
                                        onGoToLibrary = { currentTab = AppTab.LIBRARY },
                                        onOpenLanguagesTab = { currentTab = AppTab.LANGUAGES },
                                        onOpenAppMenu = openAppMenu
                                    )
                                }

                                AppTab.LANGUAGES -> {
                                    val activeLangChapter = activeBook?.let { b ->
                                        activeChapters.firstOrNull { it.chapterIndex == b.currentChapterIndex }
                                            ?: activeChapters.firstOrNull()
                                    }
                                    com.example.ui.screens.LanguageStudioScreen(
                                        vocabCards = allVocabCards,
                                        preferences = preferences,
                                        activeChapter = activeLangChapter,
                                        grammarState = grammarExplanationState,
                                        onReviewCard = { card, rating -> viewModel.reviewVocabCard(card, rating) },
                                        onSaveCard = { term, trans, ctx, note ->
                                            viewModel.saveVocabCard(
                                                term = term,
                                                translation = trans,
                                                contextSentence = ctx,
                                                grammarNote = note
                                            )
                                        },
                                        onCycleCardStatus = { card -> viewModel.cycleVocabCardStatus(card) },
                                        onDeleteCard = { id -> viewModel.deleteVocabCard(id) },
                                        onSpeakText = { text -> viewModel.speakVocabText(text) },
                                        onPlayReviewAudio = { cards -> viewModel.playVocabReviewAudio(cards) },
                                        onExplainGrammar = { expr, ctx -> viewModel.explainGrammar(expr, ctx) },
                                        onClearGrammar = { viewModel.clearGrammarExplanation() },
                                        onExportAnki = { exportVocabAnkiLauncher.launch("glowreader_vocab_anki.tsv") },
                                        onExportCsv = { exportVocabCsvLauncher.launch("glowreader_vocab.csv") },
                                        onOpenCardSource = { card ->
                                            viewModel.jumpToVocabSource(card) { currentTab = AppTab.READER }
                                        },
                                        onHideTranslationUntilTapChange = viewModel::setLanguageHideTranslationUntilTap,
                                        onHighlightSavedWordsChange = viewModel::setLanguageHighlightSavedWords,
                                        onShadowingPauseMsChange = viewModel::setLanguageShadowingPauseMs,
                                        onOriginalRateMulChange = viewModel::setLanguageOriginalSpeechRateMul,
                                        onTranslationRateMulChange = viewModel::setLanguageTranslationSpeechRateMul,
                                        onCyclePatternChange = viewModel::setLanguageBilingualCyclePattern,
                                        onSentenceRepeatCountChange = viewModel::setLanguageSentenceRepeatCount,
                                        onOpenReader = { currentTab = AppTab.READER },
                                        onOpenAppMenu = openAppMenu
                                    )
                                }

                                AppTab.NOTES -> {
                                    NotesAndBookmarksScreen(
                                        books = books,
                                        highlights = allHighlights,
                                        bookmarks = allBookmarks,
                                        preferences = preferences,
                                        voiceSummaryLabel = appVoiceSignature.displayName,
                                        onOpenVoiceSynthesis = { showNotesVoiceSynthesisSheet = true },
                                        onJumpToBookChapter = { bookId, chIdx ->
                                            viewModel.openBook(bookId, chIdx)
                                        },
                                        onListenNote = { title, text ->
                                            viewModel.listenNoteText(title, text)
                                        },
                                        onUpdateHighlight = { id, note, color, markStyle ->
                                            viewModel.updateHighlight(id, note, color, markStyle)
                                        },
                                        onDeleteHighlight = { id -> viewModel.deleteHighlight(id) },
                                        onDeleteBookmark = { id -> viewModel.deleteBookmark(id) },
                                        onExportNotes = triggerNotesExport,
                                        onOpenAppMenu = openAppMenu
                                    )
                                }

                                AppTab.HISTORY -> {
                                    com.example.ui.screens.ReadingHistoryAndCalendarScreen(
                                        books = books,
                                        sessions = readingSessions,
                                        bookMetaList = bookReadingMetaList,
                                        reminders = readingReminders,
                                        preferences = preferences,
                                        onJumpToBookChapter = { bookId, chIdx ->
                                            viewModel.openBook(bookId, chIdx)
                                        },
                                        onDeleteSession = { id -> viewModel.deleteReadingSession(id) },
                                        onSaveReminder = { rem -> viewModel.upsertReadingReminder(rem) },
                                        onToggleReminder = { id, enabled -> viewModel.toggleReadingReminder(id, enabled) },
                                        onDeleteReminder = { id -> viewModel.deleteReadingReminder(id) },
                                        onUpdateBookMeta = { bookId, status, targetDate ->
                                            viewModel.updateBookReadingMeta(bookId, status, targetDate)
                                        },
                                        onUpdateGoalAndRest = { min, ch, unit, mask ->
                                            viewModel.updateReadingGoalAndRest(min, ch, unit, mask)
                                        },
                                        onToggleRestDateKey = { key -> viewModel.toggleRestDateKey(key) },
                                        onRequestNotifPermission = { requestNotifPermissionIfNeeded(true) },
                                        onAddManualSession = { session -> viewModel.addManualReadingSession(session) },
                                        onUpdateAnnualGoalBooks = { target -> viewModel.updateAnnualReadingGoalBooks(target) },
                                        onExportLocalBackup = {
                                            val day = com.example.engine.ReadingHabitEngine.formatDayKey(System.currentTimeMillis())
                                            exportLocalBackupLauncher.launch("glowreader_backup_$day.json")
                                        },
                                        onImportLocalBackup = {
                                            importLocalBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        },
                                        onOpenAppMenu = openAppMenu
                                    )
                                }

                                AppTab.SETTINGS -> {
                                    SettingsTabHost(
                                        isSignedIn = isSignedIn,
                                        userEmail = userEmail,
                                        preferences = preferences,
                                        audioState = audioState,
                                        neuralVoiceActions = neuralActions,
                                        translationVoiceActions = translationActions,
                                        activeBookCoverHex = resolvedCoverHex,
                                        sleepTimerState = sleepTimerState,
                                        aiTestState = aiTestState,
                                        viewModel = viewModel,
                                        onRequestNotifPermission = { requestNotifPermissionIfNeeded(true) },
                                        onRequestSignIn = onRequestSignIn,
                                        onSignOut = { signOutUser(credentialManager, scope) },
                                        onDeleteAccount = {
                                            viewModel.deleteGoogleAccount(
                                                onRequiresReauth = {
                                                    requestGoogleIdToken(
                                                        context = context,
                                                        credentialManager = credentialManager,
                                                        scope = scope,
                                                        onToken = { token ->
                                                            viewModel.reauthenticateAndDeleteGoogleAccount(token) {
                                                                signOutUser(credentialManager, scope)
                                                            }
                                                        },
                                                        onError = { msg ->
                                                            scope.launch {
                                                                snackbarHostState.showSnackbar(msg)
                                                            }
                                                        }
                                                    )
                                                },
                                                onDeleted = {
                                                    signOutUser(credentialManager, scope)
                                                }
                                            )
                                        },
                                        onOpenWebDavSync = { showWebDavDialog = true },
                                        onExportJsonBackup = {
                                            exportLocalBackupLauncher.launch("glowreader-backup.json")
                                        },
                                        onImportJsonBackup = {
                                            importLocalBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        },
                                        onOpenAppMenu = openAppMenu
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = showMiniPlayerOutsideReader,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            ) {
                                PersistentAudioMiniPlayer(
                                    activeBook = activeBook,
                                    chapters = activeChapters,
                                    audioState = audioState,
                                    notesAudioState = notesAudioState,
                                    onOpenReader = { currentTab = AppTab.READER },
                                    onTogglePlayPause = {
                                        if (notesAudioState.isActive && !audioState.isPlaying) {
                                            viewModel.toggleNotesAudioPlayPause()
                                        } else if (audioState.isPlaying) {
                                            viewModel.pauseAudioPlayback()
                                        } else {
                                            val activeIdx = audioState.activeChapterId?.let { chId ->
                                                activeChapters.firstOrNull { it.id == chId }?.chapterIndex
                                            }
                                            viewModel.togglePlayCurrentChapter(chapterIndexOverride = activeIdx)
                                        }
                                    },
                                    onSkipPrev = {
                                        if (notesAudioState.isActive && !audioState.isPlaying) {
                                            viewModel.skipNoteAudio(-1)
                                        } else {
                                            viewModel.skipAudioSegment(-1)
                                        }
                                    },
                                    onSkipNext = {
                                        if (notesAudioState.isActive && !audioState.isPlaying) {
                                            viewModel.skipNoteAudio(1)
                                        } else {
                                            viewModel.skipAudioSegment(1)
                                        }
                                    },
                                    onStopPlayback = {
                                        miniPlayerDismissed = true
                                        viewModel.stopNotesAudio()
                                        viewModel.stopAudioPlayback()
                                    },
                                    onOpenVoiceSynthesis = { showNotesVoiceSynthesisSheet = true }
                                )
                            }
                        }
                    }
                }

                // Menu style 1: HEADER_DROPDOWN (top-right glassmorphic menu right beside/under + and ≡)
                AnimatedVisibility(
                    visible = isAppMenuOpen && effectiveMenuStyle == AppTabPosition.HEADER_DROPDOWN,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    HeaderDropdownAppMenuOverlay(
                        currentTab = currentTab,
                        activeBook = activeBook,
                        brandIconStyle = preferences.appBrandIconStyle,
                        onSelectTab = selectTabFromMenu,
                        onDismiss = { isAppMenuOpen = false }
                    )
                }

                // Menu style 3: COMMAND_HUB (centered floating Bento command grid)
                AnimatedVisibility(
                    visible = isAppMenuOpen && effectiveMenuStyle == AppTabPosition.COMMAND_HUB,
                    enter = fadeIn() + scaleIn(initialScale = 0.94f),
                    exit = fadeOut() + scaleOut(targetScale = 0.94f)
                ) {
                    CommandHubAppMenuOverlay(
                        currentTab = currentTab,
                        activeBook = activeBook,
                        brandIconStyle = preferences.appBrandIconStyle,
                        onSelectTab = selectTabFromMenu,
                        onDismiss = { isAppMenuOpen = false }
                    )
                }

                // Menu style 4: BOTTOM_SHEET_MENU (rising modern sheet)
                if (isAppMenuOpen && effectiveMenuStyle == AppTabPosition.BOTTOM_SHEET_MENU) {
                    BottomSheetAppMenu(
                        currentTab = currentTab,
                        activeBook = activeBook,
                        brandIconStyle = preferences.appBrandIconStyle,
                        onSelectTab = selectTabFromMenu,
                        onDismiss = { isAppMenuOpen = false }
                    )
                }

                val focusBook = activeBook
                val focusChapter = remember(activeChapters, focusBook?.currentChapterIndex, audioState.activeChapterId) {
                    activeChapters.firstOrNull { it.id == audioState.activeChapterId }
                        ?: activeChapters.firstOrNull { it.chapterIndex == focusBook?.currentChapterIndex }
                        ?: activeChapters.firstOrNull()
                }
                AnimatedVisibility(
                    visible = isTtsFocusLockActive && currentTab == AppTab.READER && focusBook != null && focusChapter != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    if (focusBook != null && focusChapter != null) {
                        val focusIdx = activeChapters.indexOfFirst { it.id == focusChapter.id }.coerceAtLeast(0)
                        com.example.ui.components.TtsFocusLockOverlay(
                            bookTitle = focusBook.title,
                            chapter = focusChapter,
                            chapterIndex = focusIdx,
                            totalChapters = activeChapters.size.coerceAtLeast(1),
                            audioState = audioState,
                            dimScreen = preferences.ttsFocusLockDimScreen,
                            keepScreenOnWhileReading = preferences.keepScreenOnWhileReading,
                            showTranslatedChapter = showTranslatedChapter,
                            translationDisplayMode = preferences.translationDisplayMode,
                            audioNarrationMode = preferences.audioNarrationMode,
                            translationTargetLang = preferences.translationTargetLang,
                            fallbackCharOffset = focusBook.currentCharOffset,
                            onTogglePlayPause = {
                                val resumeOffset = if (audioState.isPlaying || audioState.activeChapterId == focusChapter.id) {
                                    0
                                } else {
                                    focusBook.currentCharOffset
                                }
                                viewModel.togglePlayCurrentChapter(
                                    startCharOffset = resumeOffset,
                                    chapterIndexOverride = focusChapter.chapterIndex
                                )
                            },
                            onSkipPrev = { viewModel.skipAudioSegment(-1) },
                            onSkipNext = { viewModel.skipAudioSegment(1) },
                            onUnlock = { isTtsFocusLockActive = false }
                        )
                    }
                }
            }
        }
    }

    // Menu style 2: SIDE_DRAWER (ModalNavigationDrawer)
    if (effectiveMenuStyle == AppTabPosition.SIDE_DRAWER) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = currentTab != AppTab.READER && !isTtsFocusLockActive && !isAudiobookFullActive,
            drawerContent = {
                SideDrawerAppMenuContent(
                    currentTab = currentTab,
                    activeBook = activeBook,
                    brandIconStyle = preferences.appBrandIconStyle,
                    onSelectTab = selectTabFromMenu,
                    onClose = { scope.launch { drawerState.close() } }
                )
            }
        ) {
            mainShellContent()
        }
    } else {
        mainShellContent()
    }

    exportSheetBook?.let { book ->
        ExportBookSheet(
            book = book,
            isConvertingPdfToEpub = isConvertingPdfToEpub,
            isAudioExporting = batchDownloadState.isDownloading,
            onExportEpub = {
                val safeTitle = book.title.replace(" ", "_")
                exportEpubLauncher.launch("$safeTitle.epub")
            },
            onExportPdf = {
                val safeTitle = book.title.replace(" ", "_")
                exportPdfLauncher.launch("$safeTitle.pdf")
            },
            onExportMarkdown = {
                val safeTitle = com.example.engine.BookExportEngine.sanitizeEpisodeFileName(book.title)
                    .ifBlank { "livro" }
                pendingTextExportBookId = book.id
                exportBookMarkdownLauncher.launch("$safeTitle.md")
            },
            onExportTxt = {
                val safeTitle = com.example.engine.BookExportEngine.sanitizeEpisodeFileName(book.title)
                    .ifBlank { "livro" }
                pendingTextExportBookId = book.id
                exportBookTxtLauncher.launch("$safeTitle.txt")
            },
            onExportAllEpisodesTxtFolder = {
                pendingEpisodeFolderRequest = com.example.engine.EpisodeExportFormat.TXT to book.id
                exportEpisodesTreeLauncher.launch(null)
            },
            onExportAllEpisodesMdFolder = {
                pendingEpisodeFolderRequest = com.example.engine.EpisodeExportFormat.MARKDOWN to book.id
                exportEpisodesTreeLauncher.launch(null)
            },
            onExportAllEpisodesHtmlFolder = {
                pendingEpisodeFolderRequest = com.example.engine.EpisodeExportFormat.HTML to book.id
                exportEpisodesTreeLauncher.launch(null)
            },
            onExportM4a = {
                val allIdx = activeChapters.map { it.chapterIndex }
                if (allIdx.size > 1) {
                    triggerAudioExportToFolder(allIdx, AudioExportFormat.M4A)
                } else {
                    triggerAudioExport(allIdx, AudioExportFormat.M4A, book.title)
                }
            },
            onExportMp3 = {
                val allIdx = activeChapters.map { it.chapterIndex }
                if (allIdx.size > 1) {
                    triggerAudioExportToFolder(allIdx, AudioExportFormat.MP3)
                } else {
                    triggerAudioExport(allIdx, AudioExportFormat.MP3, book.title)
                }
            },
            onConvertPdfToEpub = {
                viewModel.convertActivePdfToEpub()
            },
            onOpenExternalEpub = { viewModel.openInExternalReader(preferPdf = false) },
            onOpenExternalPdf = { viewModel.openInExternalReader(preferPdf = true) },
            onDismiss = { exportSheetBook = null }
        )
    }

    if (showAccountSheet && isSignedIn) {
        GoogleAccountSheet(
            displayName = userDisplayName,
            userEmail = userEmail,
            photoUrl = userPhotoUrl,
            booksCount = books.size,
            highlightsCount = allHighlights.size,
            preferences = preferences,
            isSyncing = isCloudSyncing,
            isDeletingAccount = isDeletingAccount,
            cloudSyncError = cloudSyncError,
            onSyncNow = { viewModel.syncCloudNow() },
            onOpenCloudSettings = {
                showAccountSheet = false
                currentTab = AppTab.SETTINGS
            },
            onSignOut = {
                showAccountSheet = false
                signOutUser(credentialManager, scope)
            },
            onDeleteAccount = {
                viewModel.deleteGoogleAccount(
                    onRequiresReauth = {
                        requestGoogleIdToken(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onToken = { token ->
                                viewModel.reauthenticateAndDeleteGoogleAccount(token) {
                                    showAccountSheet = false
                                    signOutUser(credentialManager, scope)
                                }
                            },
                            onError = { msg ->
                                scope.launch {
                                    snackbarHostState.showSnackbar(msg)
                                }
                            }
                        )
                    },
                    onDeleted = {
                        showAccountSheet = false
                        signOutUser(credentialManager, scope)
                    }
                )
            },
            onOpenWebDavSync = { showWebDavDialog = true },
            onExportJsonBackup = {
                exportLocalBackupLauncher.launch("glowreader-backup.json")
            },
            onImportJsonBackup = {
                importLocalBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onDismiss = { showAccountSheet = false }
        )
    }

    if (showWebDavDialog) {
        WebDavSyncDialog(
            state = webDavState,
            onSaveAndSync = { url, user, pass, file ->
                viewModel.saveAndSyncWebDav(url, user, pass, file)
            },
            onTestConnection = { url, user, pass, file ->
                viewModel.testWebDavConnection(url, user, pass, file)
            },
            onClearConfig = { viewModel.clearWebDavConfig() },
            onDismiss = { showWebDavDialog = false }
        )
    }

    pendingSettingsConflict?.takeIf { dismissedConflictTs != it.remoteUpdatedAtMillis }?.let { conflict ->
        val remoteDateLabel = remember(conflict.remoteUpdatedAtMillis) {
            java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date(conflict.remoteUpdatedAtMillis))
        }
        val diffCategories = conflict.diffSummary.previewLabels.joinToString(", ")
        AlertDialog(
            onDismissRequest = { dismissedConflictTs = conflict.remoteUpdatedAtMillis },
            title = { Text("Definições diferentes na nuvem") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildString {
                            append("Foram detetadas ${conflict.diffSummary.changedCount} diferença(s)")
                            if (diffCategories.isNotBlank()) append(" em: $diffCategories")
                            append(".")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Nuvem: $remoteDateLabel · ${com.example.data.local.SettingsBackupCodec.formatByteSize(conflict.remoteSizeBytes)}\nEste telemóvel: ${com.example.data.local.SettingsBackupCodec.formatByteSize(conflict.localSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        dismissedConflictTs = null
                        viewModel.useCloudSettingsConflict()
                    },
                    modifier = Modifier.testTag("dialog_conflict_use_cloud")
                ) {
                    Text("Usar da nuvem")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dismissedConflictTs = null
                        viewModel.keepLocalSettingsConflict()
                    },
                    modifier = Modifier.testTag("dialog_conflict_keep_local")
                ) {
                    Text("Manter deste telemóvel")
                }
            }
        )
    }

    pendingPdfModeChoiceBookId?.let { choiceBookId ->
        val pdfBook = books.firstOrNull { it.id == choiceBookId } ?: activeBook
        AlertDialog(
            onDismissRequest = { viewModel.dismissPdfModeChoice() },
            title = { Text("Como deseja ler este PDF?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = pdfBook?.title?.let { "Escolha o modo de leitura para \"$it\":" }
                            ?: "Escolha como deseja abrir o documento PDF:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = { viewModel.choosePdfOpenMode(choiceBookId, reflowMode = false) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_mode_original_btn")
                    ) {
                        Text("PDF Original (Vertical / Página)")
                    }
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            viewModel.choosePdfOpenMode(
                                bookId = choiceBookId,
                                reflowMode = true,
                                convertToEpubWithImages = false
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_mode_reflow_btn")
                    ) {
                        Text("Reflow Rápido (Texto Adaptável)")
                    }
                    androidx.compose.material3.FilledTonalButton(
                        onClick = {
                            viewModel.choosePdfOpenMode(
                                bookId = choiceBookId,
                                reflowMode = true,
                                convertToEpubWithImages = true
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pdf_mode_reflow_images_btn")
                    ) {
                        Text("Reflow Completo + Imagens & OCR")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPdfModeChoice() }) {
                    Text("Manter PDF")
                }
            }
        )
    }

    if (showNotesVoiceSynthesisSheet) {
        PlayerSpeechSynthesisSheet(
            preferences = preferences,
            audioState = audioState,
            onTtsUseMicrosoftOnlineChange = viewModel::setTtsUseMicrosoftOnline,
            onTtsOnlineBackendChange = viewModel::setTtsOnlineBackend,
            onTtsNeuralOfflineChange = viewModel::setTtsNeuralOfflineEnabled,
            neuralVoiceActions = neuralActions,
            translationVoiceActions = translationActions,
            onSwitchTtsEngine = viewModel::switchTtsEngine,
            onSelectTtsVoice = viewModel::selectTtsVoice,
            onSelectAndroidDialogueVoice = viewModel::setAndroidDialogueVoice,
            onSelectMsNarrationVoice = viewModel::setMsNarrationVoice,
            onSelectMsDialogueVoice = viewModel::setMsDialogueVoice,
            onTtsDialogueVoiceEnabledChange = viewModel::setTtsDialogueVoiceEnabled,
            onRefreshMsVoices = viewModel::refreshMicrosoftVoices,
            onPreviewVoice = viewModel::previewTtsVoice,
            onPreviewMsVoice = viewModel::previewMsVoice,
            onSpeechRateChange = viewModel::setTtsRate,
            onPitchChange = viewModel::setTtsPitch,
            onTtsReadFiguresAndTablesChange = viewModel::setTtsReadFiguresAndTables,
            onTtsVoiceQualityChange = viewModel::setTtsVoiceQuality,
            onTtsExpressivenessChange = viewModel::setTtsExpressiveness,
            onTtsSentencePauseMsChange = viewModel::setTtsSentencePauseMs,
            onTtsPreloadChaptersChange = { enabled ->
                if (enabled) requestNotifPermissionIfNeeded(true)
                viewModel.setTtsPreloadChapters(enabled)
            },
            onTtsPrefetchThreadsChange = viewModel::setTtsPrefetchThreads,
            onDismiss = { showNotesVoiceSynthesisSheet = false }
        )
    }
}

@Composable
private fun ActiveBookMenuShortcutCard(
    activeBook: BookEntity,
    isOnReader: Boolean,
    onOpenReader: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.32f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpenReader)
            .testTag("menu_resume_book_btn")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isOnReader) "Lendo agora" else "Continuar lendo",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.primary
                )
                Text(
                    text = activeBook.title,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Abrir no leitor",
                tint = theme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HeaderDropdownAppMenuOverlay(
    currentTab: AppTab,
    activeBook: BookEntity?,
    brandIconStyle: AppBrandIconStyle,
    onSelectTab: (AppTab) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.28f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 58.dp, end = 12.dp, start = 20.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            Surface(
                color = theme.glassSurfaceStrong,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.42f)),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .widthIn(min = 248.dp, max = 304.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .testTag("app_menu_header_dropdown")
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlowReaderBrandIcon(style = brandIconStyle, sizeDp = 30.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "GlowReader",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = theme.onSurface
                            )
                            Text(
                                text = "Navegação rápida",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("close_app_menu_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fechar menu",
                                tint = theme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (activeBook != null && currentTab != AppTab.READER) {
                        ActiveBookMenuShortcutCard(
                            activeBook = activeBook,
                            isOnReader = false,
                            onOpenReader = { onSelectTab(AppTab.READER) }
                        )
                    }

                    HorizontalDivider(color = theme.glassBorder.copy(alpha = 0.6f))

                    AppTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        val itemShape = RoundedCornerShape(14.dp)
                        Surface(
                            color = if (selected) theme.primary.copy(alpha = 0.16f) else Color.Transparent,
                            shape = itemShape,
                            border = if (selected) BorderStroke(1.dp, theme.primary.copy(alpha = 0.4f)) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(itemShape)
                                .clickable { onSelectTab(tab) }
                                .testTag(tab.testTag)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon(selected, layoutProfile.appIcons),
                                    contentDescription = tab.label,
                                    tint = if (selected) theme.primary else theme.onSurfaceVariant,
                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) theme.primary else theme.onSurface
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Aba ativa",
                                        tint = theme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideDrawerAppMenuContent(
    currentTab: AppTab,
    activeBook: BookEntity?,
    brandIconStyle: AppBrandIconStyle,
    onSelectTab: (AppTab) -> Unit,
    onClose: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    ModalDrawerSheet(
        drawerContainerColor = theme.glassSurfaceStrong,
        drawerContentColor = theme.onSurface,
        windowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .widthIn(max = 310.dp)
            .testTag("app_menu_side_drawer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlowReaderBrandIcon(style = brandIconStyle, sizeDp = 38.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GlowReader",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface
                    )
                    Text(
                        text = "Menu Lateral (≡)",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_app_menu_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar gaveta")
                }
            }

            if (activeBook != null && currentTab != AppTab.READER) {
                ActiveBookMenuShortcutCard(
                    activeBook = activeBook,
                    isOnReader = false,
                    onOpenReader = { onSelectTab(AppTab.READER) }
                )
            }

            HorizontalDivider(color = theme.glassBorder)

            AppTab.entries.forEach { tab ->
                val selected = currentTab == tab
                NavigationDrawerItem(
                    label = {
                        Column {
                            Text(
                                text = tab.label,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                            Text(
                                text = tab.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        Icon(
                            imageVector = tab.icon(selected, layoutProfile.appIcons),
                            contentDescription = tab.label,
                            modifier = Modifier.size(scaledIconSize(22.dp))
                        )
                    },
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = theme.primaryContainer.copy(alpha = 0.72f),
                        selectedIconColor = theme.primary,
                        selectedTextColor = theme.primary,
                        unselectedContainerColor = Color.Transparent,
                        unselectedIconColor = theme.onSurfaceVariant,
                        unselectedTextColor = theme.onSurface
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag(tab.testTag)
                )
            }
        }
    }
}

@Composable
private fun CommandHubAppMenuOverlay(
    currentTab: AppTab,
    activeBook: BookEntity?,
    brandIconStyle: AppBrandIconStyle,
    onSelectTab: (AppTab) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = theme.glassSurfaceStrong,
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.45f)),
            shadowElevation = 20.dp,
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("app_menu_command_hub")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlowReaderBrandIcon(style = brandIconStyle, sizeDp = 40.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hub de Navegação",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = "Escolha onde ir • Estilo Bento",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_app_menu_btn")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar hub")
                    }
                }

                if (activeBook != null && currentTab != AppTab.READER) {
                    ActiveBookMenuShortcutCard(
                        activeBook = activeBook,
                        isOnReader = false,
                        onOpenReader = { onSelectTab(AppTab.READER) }
                    )
                }

                AppTab.entries.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { tab ->
                            val selected = currentTab == tab
                            Surface(
                                color = if (selected) theme.primaryContainer.copy(alpha = 0.78f) else theme.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) theme.primary else theme.glassBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 76.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { onSelectTab(tab) }
                                    .testTag(tab.testTag)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (selected) theme.primary else theme.primary.copy(alpha = 0.14f)
                                                )
                                        ) {
                                            Icon(
                                                imageVector = tab.icon(selected, layoutProfile.appIcons),
                                                contentDescription = tab.label,
                                                tint = if (selected) theme.onPrimary else theme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = theme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) theme.primary else theme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = tab.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BottomSheetAppMenu(
    currentTab: AppTab,
    activeBook: BookEntity?,
    brandIconStyle: AppBrandIconStyle,
    onSelectTab: (AppTab) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.glassSurfaceStrong,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp)
                .testTag("app_menu_bottom_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlowReaderBrandIcon(style = brandIconStyle, sizeDp = 36.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "GlowReader",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface
                    )
                    Text(
                        text = "Painel Inferior (≡)",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close_app_menu_btn")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar painel")
                }
            }

            if (activeBook != null && currentTab != AppTab.READER) {
                ActiveBookMenuShortcutCard(
                    activeBook = activeBook,
                    isOnReader = false,
                    onOpenReader = { onSelectTab(AppTab.READER) }
                )
            }

            AppTab.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { tab ->
                        val selected = currentTab == tab
                        Surface(
                            color = if (selected) theme.primaryContainer.copy(alpha = 0.72f) else theme.surface.copy(alpha = 0.85f),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) theme.primary else theme.glassBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 60.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectTab(tab) }
                                .testTag(tab.testTag)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon(selected, layoutProfile.appIcons),
                                    contentDescription = tab.label,
                                    tint = if (selected) theme.primary else theme.onSurfaceVariant,
                                    modifier = Modifier.size(scaledIconSize(22.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (selected) theme.primary else theme.onSurface,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = tab.description,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTabHost(
    books: List<BookEntity>,
    isBooksLoaded: Boolean,
    preferences: ReaderPreferences,
    isImporting: Boolean,
    webImportProgress: Pair<Int, Int>?,
    webImportStageText: String? = null,
    lastAddedBookEvent: Pair<String, Long>? = null,
    isCheckingUpdates: Boolean,
    isSignedIn: Boolean,
    cloudSyncError: String?,
    onRequestSignIn: () -> Unit,
    onOpenAccountSheet: () -> Unit = onRequestSignIn,
    viewModel: LuminaViewModel,
    onImportFileClick: () -> Unit,
    onOpenExportSheet: (BookEntity) -> Unit,
    onOpenAppMenu: () -> Unit = {}
) {
    LibraryScreen(
        books = books,
        isBooksLoaded = isBooksLoaded,
        preferences = preferences,
        isImporting = isImporting,
        webImportProgress = webImportProgress,
        webImportStageText = webImportStageText,
        lastAddedBookEvent = lastAddedBookEvent,
        isCheckingUpdates = isCheckingUpdates,
        isSignedIn = isSignedIn,
        cloudSyncError = cloudSyncError,
        onRequestSignIn = onRequestSignIn,
        onOpenAccountSheet = onOpenAccountSheet,
        onOpenBook = { id -> viewModel.openBook(id) },
        onImportFileClick = onImportFileClick,
        onImportWebUrl = { url, autoUpdate -> viewModel.importWebUrl(url, autoUpdate) },
        onImportCopiedText = { title, body -> viewModel.importCopiedText(title, body) },
        onCheckUpdatesForBook = { id -> viewModel.checkUpdatesForBook(id, silentIfNone = false) },
        onCheckAllFicsUpdates = { viewModel.checkAllAutoUpdateFics(silentIfNone = false) },
        onToggleAutoUpdate = { id, enabled -> viewModel.toggleAutoUpdateChapters(id, enabled) },
        onUpdateCollectionTag = { id, tag -> viewModel.updateBookCollection(id, tag) },
        onUpdateBookDetails = { id, title, author, tag, hex ->
            viewModel.updateBookDetails(id, title, author, tag, hex)
        },
        onLibraryLayoutChange = { mode -> viewModel.setLibraryLayoutMode(mode) },
        onLibraryGridColumnsChange = { cols -> viewModel.setLibraryGridColumns(cols) },
        onHomeTitleChange = { title -> viewModel.setHomeTitle(title) },
        onToggleShowHeroOnHome = { show -> viewModel.setShowHeroOnHome(show) },
        onToggleShowHomeStatsBar = { show -> viewModel.setShowHomeStatsBar(show) },
        onToggleShowHomeSearchBar = { show -> viewModel.setShowHomeSearchBar(show) },
        onToggleShowHomeFilterChips = { show -> viewModel.setShowHomeFilterChips(show) },
        onMoveHomeSection = { sec, delta -> viewModel.moveHomeSection(sec, delta) },
        onResetHomeCustomization = { viewModel.resetHomeCustomization() },
        onToggleShowProgressOnCovers = { show -> viewModel.setShowProgressOnCovers(show) },
        onGenerateSmartCover = { id -> viewModel.generateSmartCover(id) },
        onSetCustomCoverFromUri = { id, uri -> viewModel.setCustomBookCoverFromUri(id, uri) },
        onSetCustomCoverFromUrl = { id, url -> viewModel.setCustomBookCoverFromUrl(id, url) },
        onDeleteBook = { id -> viewModel.deleteBook(id) },
        onCreateFolder = { name -> viewModel.addCustomFolder(name) },
        onMoveBooksToFolder = { ids, folder -> viewModel.moveBooksToFolder(ids, folder) },
        onDeleteBooksBatch = { ids -> viewModel.deleteBooks(ids) },
        onSetBooksProgressBatch = { ids, markRead -> viewModel.setBooksProgressBatch(ids, markRead) },
        onDeleteOfflineAudioBatch = { ids -> viewModel.deleteOfflineAudioForBooks(ids) },
        onOpenExportSheet = onOpenExportSheet,
        onOpenAppMenu = onOpenAppMenu
    )
}

@Composable
private fun ReaderTabHost(
    book: BookEntity?,
    chapters: List<com.example.data.local.ChapterEntity>,
    highlights: List<HighlightEntity>,
    allBookHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: com.example.engine.AudioPlaybackUiState,
    neuralVoiceActions: NeuralVoiceActions,
    translationVoiceActions: TranslationVoiceActions = TranslationVoiceActions(),
    sleepTimerState: com.example.engine.SleepTimerUiState,
    notesAudioState: com.example.engine.NotesAudioUiState,
    batchDownloadState: com.example.ui.BatchDownloadState,
    smartInsightState: com.example.ui.AiTaskState<com.example.data.remote.SmartChapterInsight>,
    smartIndexState: com.example.ui.AiTaskState<List<com.example.data.remote.SmartIndexEntry>>,
    translationState: com.example.ui.AiTaskState<String>,
    dictionaryState: com.example.ui.AiTaskState<com.example.data.remote.DictionaryLookupResult>,
    showTranslatedChapter: Boolean,
    isImporting: Boolean,
    isLoadingChapters: Boolean,
    isCheckingUpdates: Boolean,
    isConvertingPdfToEpub: Boolean,
    isRepairingReflow: Boolean,
    describingMediaId: String?,
    bookSearchQuery: String,
    bookSearchResults: List<com.example.ui.ChapterSearchMatch>,
    pendingScrollRatio: Float?,
    pendingScrollTarget: com.example.ui.PendingScrollTarget?,
    geminiChatMessages: List<com.example.ui.GeminiChatMessage>,
    isAudiobookFullscreen: Boolean,
    isTtsFocusLockActive: Boolean,
    hasOuterBottomBar: Boolean,
    viewModel: LuminaViewModel,
    onAudiobookFullscreenChange: (Boolean) -> Unit,
    onEnterTtsFocusLock: () -> Unit,
    onExportChaptersAudio: (List<Int>, AudioExportFormat) -> Unit,
    onExportChaptersAudioWithMode: (List<Int>, AudioExportFormat, OfflineAudioDownloadMode) -> Unit,
    onExportChaptersAudioToFolder: (List<Int>, AudioExportFormat) -> Unit,
    onExportChaptersAudioToFolderWithMode: (List<Int>, AudioExportFormat, OfflineAudioDownloadMode) -> Unit,
    onOpenAiSettings: () -> Unit,
    onExportEpub: () -> Unit,
    onExportPdf: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportTxt: () -> Unit,
    onExportAllEpisodesToFolder: (com.example.engine.EpisodeExportFormat) -> Unit,
    onRequestNotifPermission: () -> Unit,
    onGoToLibrary: () -> Unit,
    onOpenLanguagesTab: () -> Unit = {},
    onOpenAppMenu: () -> Unit = {}
) {
    val offlineAudioMetaByChapterId by viewModel.offlineAudioMetaByChapterId.collectAsStateWithLifecycle()
    val bookTranslationProgress by viewModel.bookTranslationProgress.collectAsStateWithLifecycle()
    val activeBackgroundBookTranslations by viewModel.activeBackgroundBookTranslations.collectAsStateWithLifecycle()
    val canUndoReaderTextEdit by viewModel.canUndoReaderTextEdit.collectAsStateWithLifecycle()
    val lastReaderTextUndoLabel by viewModel.lastReaderTextUndoLabel.collectAsStateWithLifecycle()
    val currentVoiceSig = rememberCurrentVoiceSignature(preferences, audioState, viewModel)
    val chapterRepeatActions = rememberChapterRepeatActions(viewModel)
    val paragraphRepeatActions = rememberParagraphRepeatActions(viewModel)
    val bindings = remember(viewModel, onRequestNotifPermission) {
        ReaderHostBindings(viewModel, onRequestNotifPermission)
    }
    ReaderScreen(
        book = book,
        chapters = chapters,
        highlights = highlights,
        allBookHighlights = allBookHighlights,
        preferences = preferences,
        audioState = audioState,
        sleepTimerState = sleepTimerState,
        chapterRepeatActions = chapterRepeatActions,
        paragraphRepeatActions = paragraphRepeatActions,
        notesAudioState = notesAudioState,
        sleepTimerExpiredEvent = viewModel.sleepTimerExpiredEvent,
        batchDownloadState = batchDownloadState,
        smartInsightState = smartInsightState,
        smartIndexState = smartIndexState,
        translationState = translationState,
        dictionaryState = dictionaryState,
        showTranslatedChapter = showTranslatedChapter,
        isImporting = isImporting,
        isLoadingChapters = isLoadingChapters,
        isCheckingUpdates = isCheckingUpdates,
        isConvertingPdfToEpub = isConvertingPdfToEpub,
        isRepairingReflow = isRepairingReflow,
        describingMediaId = describingMediaId,
        bookSearchQuery = bookSearchQuery,
        bookSearchResults = bookSearchResults,
        pendingScrollRatio = pendingScrollRatio,
        pendingScrollTarget = pendingScrollTarget,
        geminiChatMessages = geminiChatMessages,
        onSelectChapter = bindings.selectChapter,
        onContinuousVisibleChapter = bindings.continuousVisibleChapter,
        onSaveReadingPosition = bindings.saveReadingPosition,
        onJumpToLocation = bindings.jumpToLocation,
        onTogglePdfReflow = bindings.togglePdfReflow,
        onExtractPdfPageWithGemini = bindings.extractPdfPageWithGemini,
        onConvertPdfToEpub = bindings.convertPdfToEpub,
        onRepairReflowWithAi = bindings.repairReflowWithAi,
        onDescribeChapterMedia = bindings.describeChapterMedia,
        onListenChapterMedia = bindings.listenChapterMedia,
        onTogglePlayPause = bindings.togglePlayPause,
        onSeekAudioFraction = bindings.seekAudioFraction,
        onSkipSegment = bindings.skipSegment,
        onDownloadCurrentChapterAudio = bindings.downloadCurrentChapterAudio,
        onDownloadChaptersAudio = bindings.downloadChaptersAudio,
        onDownloadChaptersAudioWithMode = bindings.downloadChaptersAudioWithMode,
        onRedownloadChaptersWithCurrentVoice = bindings.redownloadChaptersWithCurrentVoice,
        onDownloadEntireBookAudio = bindings.downloadEntireBookAudio,
        currentVoiceKey = currentVoiceSig.voiceKey,
        currentVoiceLabel = currentVoiceSig.displayName,
        offlineAudioMetaByChapterId = offlineAudioMetaByChapterId,
        onOfflineAudioRetentionDaysChange = bindings.offlineAudioRetentionDaysChange,
        onPreferLiveVoiceOnMismatchChange = bindings.preferLiveVoiceOnMismatchChange,
        onDeleteChaptersOfflineAudio = bindings.deleteChaptersOfflineAudio,
        onDeleteBookOfflineAudio = bindings.deleteBookOfflineAudio,
        onExportChaptersAudio = onExportChaptersAudio,
        onExportChaptersAudioWithMode = onExportChaptersAudioWithMode,
        onExportChaptersAudioToFolder = onExportChaptersAudioToFolder,
        onExportChaptersAudioToFolderWithMode = onExportChaptersAudioToFolderWithMode,
        onCancelBatchDownload = bindings.cancelBatchDownload,
        onCancelAndDiscardBatchDownload = bindings.cancelAndDiscardBatchDownload,
        onResumePausedBatchDownload = bindings.resumePausedBatchDownload,
        onDiscardPausedBatchDownload = bindings.discardPausedBatchDownload,
        onDismissCancelledBatchDownload = bindings.dismissCancelledBatchDownload,
        onCycleSpeechRate = { bindings.cycleSpeechRate(preferences.ttsSpeechRate) },
        onSwitchTtsEngine = bindings.switchTtsEngine,
        onTtsUseMicrosoftOnlineChange = bindings.ttsUseMicrosoftOnlineChange,
        onTtsOnlineBackendChange = bindings.ttsOnlineBackendChange,
        onTtsNeuralOfflineChange = bindings.ttsNeuralOfflineChange,
        neuralVoiceActions = neuralVoiceActions,
        translationVoiceActions = translationVoiceActions,
        onSelectTtsVoice = bindings.selectTtsVoice,
        onSelectAndroidDialogueVoice = bindings.selectAndroidDialogueVoice,
        onSelectMsNarrationVoice = bindings.selectMsNarrationVoice,
        onSelectMsDialogueVoice = bindings.selectMsDialogueVoice,
        onTtsDialogueVoiceEnabledChange = bindings.ttsDialogueVoiceEnabledChange,
        onRefreshMsVoices = bindings.refreshMsVoices,
        onPreviewVoice = bindings.previewVoice,
        onPreviewMsVoice = bindings.previewMsVoice,
        onSpeechRateChange = bindings.speechRateChange,
        onPitchChange = bindings.pitchChange,
        onTtsNotificationChange = bindings.ttsNotificationChange,
        onTtsReadFiguresAndTablesChange = bindings.ttsReadFiguresAndTablesChange,
        onTtsVoiceQualityChange = bindings.ttsVoiceQualityChange,
        onTtsExpressivenessChange = bindings.ttsExpressivenessChange,
        onTtsSentencePauseMsChange = bindings.ttsSentencePauseMsChange,
        onTtsPreloadChaptersChange = bindings.ttsPreloadChaptersChange,
        onTtsPrefetchThreadsChange = bindings.ttsPrefetchThreadsChange,
        onUpsertPronunciationRule = bindings.upsertPronunciationRule,
        onRemovePronunciationRule = bindings.removePronunciationRule,
        onPreviewPronunciation = bindings.previewPronunciation,
        onStartSleepMinutes = bindings.startSleepMinutes,
        onStartSleepChapters = bindings.startSleepChapters,
        onCancelSleepTimer = bindings.cancelSleepTimer,
        onListenBookNotes = bindings.listenBookNotes,
        onListenNoteText = bindings.listenNoteText,
        onToggleNotesAudioPlayPause = bindings.toggleNotesAudioPlayPause,
        onSkipNoteAudio = bindings.skipNoteAudio,
        onStopNotesAudio = bindings.stopNotesAudio,
        onReadingModeChange = bindings.readingModeChange,
        onReaderLayoutStyleChange = bindings.readerLayoutStyleChange,
        onAppTabPositionChange = bindings.appTabPositionChange,
        onAppIconPackChange = bindings.appIconPackChange,
        onAppBrandIconStyleChange = bindings.appBrandIconStyleChange,
        onPlayerVisualStyleChange = bindings.playerVisualStyleChange,
        onAudiobookPlayerModeChange = bindings.audiobookPlayerModeChange,
        onAudiobookPlayerShowTextChange = bindings.audiobookPlayerShowTextChange,
        onAudiobookPlayerLayoutChange = bindings.audiobookPlayerLayoutChange,
        isAudiobookFullscreen = isAudiobookFullscreen,
        onAudiobookFullscreenChange = onAudiobookFullscreenChange,
        isTtsFocusLockActive = isTtsFocusLockActive,
        onEnterTtsFocusLock = onEnterTtsFocusLock,
        onAutoHideTabsOnReadChange = bindings.autoHideTabsOnReadChange,
        onTapWordQuickMenuChange = bindings.tapWordQuickMenuChange,
        onShowPageFrameChange = bindings.showPageFrameChange,
        onKeepScreenOnWhileReadingChange = bindings.keepScreenOnWhileReadingChange,
        hasOuterBottomBar = hasOuterBottomBar,
        onSelectTheme = bindings.selectTheme,
        onSelectAccentColor = bindings.selectAccentColor,
        onDefaultHighlightStyleChange = bindings.defaultHighlightStyleChange,
        onHighlightOpacityChange = bindings.highlightOpacityChange,
        onAddCustomHighlightColor = bindings.addCustomHighlightColor,
        onRemoveCustomHighlightColor = bindings.removeCustomHighlightColor,
        onSelectFont = bindings.selectFont,
        onFontSizeChange = bindings.fontSizeChange,
        onLineHeightChange = bindings.lineHeightChange,
        onLetterSpacingChange = bindings.letterSpacingChange,
        onParagraphSpacingChange = bindings.paragraphSpacingChange,
        onHorizontalPaddingChange = bindings.horizontalPaddingChange,
        onTextAlignChange = bindings.textAlignChange,
        onBoldTextChange = bindings.boldTextChange,
        onHyphenationChange = bindings.hyphenationChange,
        onAutoScrollSpeedChange = bindings.autoScrollSpeedChange,
        onAudioNarrationModeChange = bindings.audioNarrationModeChange,
        onTranslationLangChange = bindings.translationLangChange,
        onAnalyzeChapter = bindings.analyzeChapter,
        onGenerateSmartIndex = bindings.generateSmartIndex,
        onCheckBookUpdates = { book?.id?.let { viewModel.checkUpdatesForBook(it, silentIfNone = false) } },
        onSaveSmartBookmark = bindings.saveSmartBookmark,
        onTranslateChapter = bindings.translateChapter,
        onToggleTranslatedView = bindings.toggleTranslatedView,
        onTranslationDisplayModeChange = bindings.translationDisplayModeChange,
        onLookupDictionary = bindings.lookupDictionary,
        onSaveToVocab = { term, translation, contextSentence, chIdx ->
            viewModel.saveVocabCard(
                term = term,
                translation = translation,
                contextSentence = contextSentence,
                sourceBookId = book?.id,
                sourceBookTitle = book?.title,
                sourceChapterIndex = chIdx
            )
        },
        onExplainGrammarInStudio = { expr, ctx ->
            viewModel.explainGrammar(expr, ctx)
            onOpenLanguagesTab()
        },
        onBookSearchQueryChange = bindings.bookSearchQueryChange,
        onSelectSearchMatch = bindings.selectSearchMatch,
        onConsumePendingScrollRatio = bindings.consumePendingScrollRatio,
        onSendGeminiMessage = bindings.sendGeminiMessage,
        onRegenerateGeminiMessage = bindings.regenerateGeminiMessage,
        onClearGeminiChat = bindings.clearGeminiChat,
        onSelectAiProvider = bindings.selectAiProvider,
        onSelectAiModel = bindings.selectAiModel,
        onSaveAiApiKey = bindings.saveAiApiKey,
        onSelectActiveGeminiApiKey = bindings.selectActiveGeminiApiKey,
        onPreferredTranslatorEngineChange = bindings.preferredTranslatorEngineChange,
        onPreferredWordTranslatorEngineChange = bindings.preferredWordTranslatorEngineChange,
        onBilingualAutoVoiceChange = bindings.bilingualAutoVoiceChange,
        bookTranslationProgress = bookTranslationProgress,
        onTranslateEntireBook = bindings.translateEntireBook,
        onRetranslateEntireBook = bindings.retranslateEntireBook,
        onCancelBookTranslation = bindings.cancelBookTranslation,
        onCancelChapterTranslation = bindings.cancelChapterTranslation,
        backgroundBookTranslations = activeBackgroundBookTranslations,
        onCancelBackgroundBookTranslation = bindings.cancelBackgroundBookTranslation,
        onListenFromHereOffset = bindings.listenFromHereOffset,
        onEditChapterTextRange = bindings.editChapterTextRange,
        canUndoReaderTextEdit = canUndoReaderTextEdit,
        lastReaderTextUndoLabel = lastReaderTextUndoLabel,
        onUndoReaderTextEdit = bindings.undoReaderTextEdit,
        onSkipWordForTts = bindings.skipWordForTts,
        onLookupDictionaryWithSource = bindings.lookupDictionaryWithSource,
        onTranslateSelectionInline = bindings.translateSelectionInline,
        onExtractPdfPageOcr = bindings.extractPdfPageOcr,
        onCalibratePdfPageBoxes = bindings.calibratePdfPageBoxes,
        onPdfNaturalScrollVerticalChange = bindings.pdfNaturalScrollVerticalChange,
        onOcrLanguageChange = bindings.ocrLanguageChange,
        onOpenAiSettings = onOpenAiSettings,
        onSaveHighlight = bindings.saveHighlight,
        onUpdateExistingHighlight = bindings.updateExistingHighlight,
        onRemoveHighlightsInRange = bindings.removeHighlightsInRange,
        onAddBookmark = bindings.addBookmark,
        onExportEpub = onExportEpub,
        onExportPdf = onExportPdf,
        onExportMarkdown = onExportMarkdown,
        onExportTxt = onExportTxt,
        onExportAllEpisodesToFolder = onExportAllEpisodesToFolder,
        onOpenExternalReader = bindings.openExternalReader,
        onGoToLibrary = onGoToLibrary,
        onOpenAppMenu = onOpenAppMenu
    )
}

private class ReaderHostBindings(
    private val viewModel: LuminaViewModel,
    private val onRequestNotifPermission: () -> Unit
) {
    val selectChapter: (Int) -> Unit = { idx -> viewModel.selectChapter(idx) }
    val continuousVisibleChapter: (Int) -> Unit = viewModel::updateContinuousVisibleChapter
    val saveReadingPosition: (Int, Int) -> Unit = viewModel::saveReadingPosition
    val jumpToLocation: (Int, Int) -> Unit = viewModel::jumpToLocation
    val togglePdfReflow: (Boolean) -> Unit = viewModel::togglePdfReflow
    val extractPdfPageWithGemini: (android.graphics.Bitmap, Int) -> Unit = { bmp, pageIdx ->
        viewModel.extractPdfPageWithGemini(bmp, pageIdx)
    }
    val convertPdfToEpub: () -> Unit = { viewModel.convertActivePdfToEpub() }
    val repairReflowWithAi: () -> Unit = { viewModel.repairCurrentChapterWithAi() }
    val describeChapterMedia: (String, String) -> Unit = viewModel::describeChapterMediaWithAi
    val listenChapterMedia: (String, String) -> Unit = viewModel::speakChapterMediaBlock
    val togglePlayPause: (Int, Int?) -> Unit = { offset, chIdx ->
        viewModel.togglePlayCurrentChapter(offset, chIdx)
    }
    val seekAudioFraction: (Float) -> Unit = viewModel::seekAudioToFraction
    val skipSegment: (Int) -> Unit = viewModel::skipAudioSegment
    val downloadCurrentChapterAudio: () -> Unit = { viewModel.downloadCurrentChapterAudio() }
    val downloadChaptersAudio: (List<Int>) -> Unit = { indices -> viewModel.downloadChaptersAudio(indices) }
    val downloadChaptersAudioWithMode: (List<Int>, OfflineAudioDownloadMode, Boolean) -> Unit = { indices, mode, forceOverwrite ->
        viewModel.downloadChaptersAudio(indices, forceOverwrite = forceOverwrite, downloadMode = mode)
    }
    val redownloadChaptersWithCurrentVoice: (List<Int>) -> Unit = { indices ->
        viewModel.downloadChaptersAudio(indices, forceOverwrite = true)
    }
    val downloadEntireBookAudio: () -> Unit = viewModel::downloadEntireBookAudio
    val offlineAudioRetentionDaysChange: (Int) -> Unit = viewModel::setOfflineAudioRetentionDays
    val preferLiveVoiceOnMismatchChange: (Boolean) -> Unit = viewModel::setPreferLiveVoiceOnMismatch
    val deleteChaptersOfflineAudio: (List<Int>) -> Unit = viewModel::deleteChaptersOfflineAudio
    val deleteBookOfflineAudio: () -> Unit = viewModel::deleteBookOfflineAudio
    val cancelBatchDownload: () -> Unit = viewModel::cancelBatchAudioDownload
    val cancelAndDiscardBatchDownload: () -> Unit = viewModel::cancelAndDiscardBatchAudioDownload
    val resumePausedBatchDownload: () -> Unit = viewModel::resumePausedBatchAudioDownload
    val discardPausedBatchDownload: () -> Unit = viewModel::discardPausedBatchAudioDownload
    val dismissCancelledBatchDownload: () -> Unit = viewModel::dismissBatchDownloadCancelledMessage
    fun cycleSpeechRate(currentRate: Float) {
        val nextRate = when {
            currentRate < 1.0f -> 1.0f
            currentRate < 1.25f -> 1.25f
            currentRate < 1.5f -> 1.5f
            currentRate < 1.8f -> 1.8f
            else -> 0.85f
        }
        viewModel.setTtsRate(nextRate)
    }
    val switchTtsEngine: (String) -> Unit = viewModel::switchTtsEngine
    val ttsUseMicrosoftOnlineChange: (Boolean) -> Unit = viewModel::setTtsUseMicrosoftOnline
    val ttsOnlineBackendChange: (String) -> Unit = viewModel::setTtsOnlineBackend
    val ttsNeuralOfflineChange: (Boolean) -> Unit = viewModel::setTtsNeuralOfflineEnabled
    val selectTtsVoice: (String) -> Unit = viewModel::selectTtsVoice
    val selectAndroidDialogueVoice: (String) -> Unit = viewModel::setAndroidDialogueVoice
    val selectMsNarrationVoice: (String) -> Unit = viewModel::setMsNarrationVoice
    val selectMsDialogueVoice: (String) -> Unit = viewModel::setMsDialogueVoice
    val ttsDialogueVoiceEnabledChange: (Boolean) -> Unit = viewModel::setTtsDialogueVoiceEnabled
    val refreshMsVoices: () -> Unit = viewModel::refreshMicrosoftVoices
    val previewVoice: (Boolean) -> Unit = viewModel::previewTtsVoice
    val previewMsVoice: (String, String) -> Unit = viewModel::previewMsVoice
    val speechRateChange: (Float) -> Unit = viewModel::setTtsRate
    val pitchChange: (Float) -> Unit = viewModel::setTtsPitch
    val ttsNotificationChange: (Boolean) -> Unit = viewModel::setTtsNotificationEnabled
    val ttsReadFiguresAndTablesChange: (Boolean) -> Unit = viewModel::setTtsReadFiguresAndTables
    val ttsVoiceQualityChange: (com.example.data.local.TtsVoiceQuality) -> Unit = viewModel::setTtsVoiceQuality
    val ttsExpressivenessChange: (com.example.data.local.TtsExpressiveness) -> Unit = viewModel::setTtsExpressiveness
    val ttsSentencePauseMsChange: (Int) -> Unit = viewModel::setTtsSentencePauseMs
    val ttsPreloadChaptersChange: (Boolean) -> Unit = { enabled ->
        if (enabled) onRequestNotifPermission()
        viewModel.setTtsPreloadChapters(enabled)
    }
    val ttsPrefetchThreadsChange: (Int) -> Unit = viewModel::setTtsPrefetchThreads
    val upsertPronunciationRule: (String, String, Boolean, String?) -> Unit = viewModel::upsertPronunciationRule
    val removePronunciationRule: (String) -> Unit = viewModel::removePronunciationRule
    val previewPronunciation: (String) -> Unit = viewModel::previewPronunciation
    val startSleepMinutes: (Int) -> Unit = viewModel::startSleepTimerMinutes
    val startSleepChapters: (Int) -> Unit = viewModel::startSleepTimerChapters
    val cancelSleepTimer: () -> Unit = viewModel::cancelSleepTimer
    val listenBookNotes: () -> Unit = {
        viewModel.listenHighlightNotes(startHighlightId = null, chapterOnly = false)
    }
    val listenNoteText: (String, String) -> Unit = viewModel::listenNoteText
    val toggleNotesAudioPlayPause: () -> Unit = viewModel::toggleNotesAudioPlayPause
    val skipNoteAudio: (Int) -> Unit = viewModel::skipNoteAudio
    val stopNotesAudio: () -> Unit = viewModel::stopNotesAudio
    val readingModeChange: (com.example.data.local.ReaderReadingMode) -> Unit = viewModel::setReadingMode
    val readerLayoutStyleChange: (com.example.data.local.ReaderLayoutStyle) -> Unit = viewModel::setReaderLayoutStyle
    val appTabPositionChange: (com.example.ui.theme.AppTabPosition) -> Unit = viewModel::setAppTabPosition
    val appIconPackChange: (com.example.ui.theme.AppIconPack) -> Unit = viewModel::setAppIconPack
    val appBrandIconStyleChange: (AppBrandIconStyle) -> Unit = viewModel::setAppBrandIconStyle
    val playerVisualStyleChange: (com.example.ui.theme.PlayerVisualStyle) -> Unit = viewModel::setPlayerVisualStyle
    val audiobookPlayerModeChange: (Boolean) -> Unit = viewModel::setAudiobookPlayerMode
    val audiobookPlayerShowTextChange: (Boolean) -> Unit = viewModel::setAudiobookPlayerShowText
    val audiobookPlayerLayoutChange: (com.example.data.local.AudiobookPlayerLayout) -> Unit = viewModel::setAudiobookPlayerLayout
    val autoHideTabsOnReadChange: (Boolean) -> Unit = viewModel::setAutoHideTabsOnRead
    val tapWordQuickMenuChange: (Boolean) -> Unit = viewModel::setTapWordQuickMenuEnabled
    val showPageFrameChange: (Boolean) -> Unit = viewModel::setShowPageFrame
    val keepScreenOnWhileReadingChange: (Boolean) -> Unit = viewModel::setKeepScreenOnWhileReading
    val selectTheme: (com.example.ui.theme.ReaderThemeMode) -> Unit = viewModel::setThemeMode
    val selectAccentColor: (com.example.ui.theme.AccentColorOption) -> Unit = viewModel::setAccentColor
    val defaultHighlightStyleChange: (com.example.ui.theme.HighlightMarkStyle) -> Unit = viewModel::setDefaultHighlightStyle
    val highlightOpacityChange: (Float) -> Unit = viewModel::setHighlightOpacity
    val addCustomHighlightColor: (String, String) -> Unit = viewModel::addCustomHighlightColor
    val removeCustomHighlightColor: (String) -> Unit = viewModel::removeCustomHighlightColor
    val selectFont: (com.example.ui.theme.ReaderFontOption) -> Unit = viewModel::setFontOption
    val fontSizeChange: (Float) -> Unit = viewModel::setFontSize
    val lineHeightChange: (Float) -> Unit = viewModel::setLineHeight
    val letterSpacingChange: (Float) -> Unit = viewModel::setLetterSpacing
    val paragraphSpacingChange: (Float) -> Unit = viewModel::setParagraphSpacing
    val horizontalPaddingChange: (Float) -> Unit = viewModel::setHorizontalPadding
    val textAlignChange: (com.example.data.local.ReaderTextAlign) -> Unit = viewModel::setTextAlign
    val boldTextChange: (Boolean) -> Unit = viewModel::setBoldText
    val hyphenationChange: (Boolean) -> Unit = viewModel::setHyphenationEnabled
    val autoScrollSpeedChange: (Float) -> Unit = viewModel::setAutoScrollSpeed
    val audioNarrationModeChange: (com.example.data.local.AudioNarrationMode) -> Unit = viewModel::setAudioNarrationMode
    val translationLangChange: (String) -> Unit = viewModel::setTranslationLanguage
    val analyzeChapter: () -> Unit = viewModel::analyzeCurrentChapterSmart
    val generateSmartIndex: () -> Unit = viewModel::generateSmartIndexForActiveBook
    val saveSmartBookmark: (com.example.data.remote.SmartBookmarkSuggestion) -> Unit = viewModel::saveSmartBookmarkSuggestion
    val translateChapter: (String) -> Unit = viewModel::translateCurrentChapter
    val toggleTranslatedView: (Boolean) -> Unit = viewModel::toggleTranslationView
    val translationDisplayModeChange: (com.example.data.local.TranslationDisplayMode) -> Unit = viewModel::setTranslationDisplayMode
    val lookupDictionary: (String, String) -> Unit = { term, sentence -> viewModel.lookupWordOrPhrase(term, sentence) }
    val bookSearchQueryChange: (String) -> Unit = viewModel::updateBookSearchQuery
    val selectSearchMatch: (com.example.ui.ChapterSearchMatch) -> Unit = viewModel::jumpToSearchMatch
    val consumePendingScrollRatio: () -> Unit = viewModel::consumePendingScrollRatio
    val sendGeminiMessage: (String) -> Unit = viewModel::sendGeminiReaderMessage
    val regenerateGeminiMessage: (String) -> Unit = viewModel::regenerateGeminiReaderMessage
    val clearGeminiChat: () -> Unit = viewModel::clearGeminiChat
    val selectAiProvider: (com.example.data.local.AiProviderOption) -> Unit = viewModel::setAiProvider
    val selectAiModel: (com.example.data.local.AiProviderOption, String) -> Unit = viewModel::setAiModelOverride
    val saveAiApiKey: (com.example.data.local.AiProviderOption, String) -> Unit = viewModel::setAiApiKey
    val selectActiveGeminiApiKey: (String) -> Unit = viewModel::selectActiveGeminiApiKey
    val preferredTranslatorEngineChange: (String) -> Unit = viewModel::setPreferredTranslatorEngine
    val preferredWordTranslatorEngineChange: (String) -> Unit = viewModel::setPreferredWordTranslatorEngine
    val bilingualAutoVoiceChange: (Boolean) -> Unit = viewModel::setBilingualAutoVoice
    val translateEntireBook: (String) -> Unit = { lang -> viewModel.translateEntireBook(lang, forceRetranslate = false) }
    val retranslateEntireBook: (String) -> Unit = { lang -> viewModel.translateEntireBook(lang, forceRetranslate = true) }
    val cancelBookTranslation: () -> Unit = { viewModel.cancelBookTranslation(null) }
    val cancelChapterTranslation: () -> Unit = { viewModel.cancelChapterTranslation(null) }
    val cancelBackgroundBookTranslation: (String) -> Unit = { bookId -> viewModel.cancelBookTranslation(bookId) }
    val listenFromHereOffset: (Int, Int) -> Unit = { offset, chIdx ->
        viewModel.togglePlayCurrentChapter(offset, chIdx, forceStart = true)
    }
    val editChapterTextRange: (Int, Int, Int, String, Boolean, Boolean) -> Unit = viewModel::editOrRemoveChapterRange
    val undoReaderTextEdit: () -> Unit = viewModel::undoLastReaderTextEdit
    val skipWordForTts: (String) -> Unit = viewModel::addSkippedTtsWord
    val lookupDictionaryWithSource: (String, String, String?) -> Unit = { term, sentence, src ->
        viewModel.lookupWordOrPhrase(term, sentence, src)
    }
    val translateSelectionInline: (String, String) -> Unit = viewModel::translateQuickSelection
    val extractPdfPageOcr: (android.graphics.Bitmap, Int, String, Boolean) -> Unit = { bmp, pageIdx, lang, useAi ->
        viewModel.extractPdfPageOcr(
            bitmap = bmp,
            pageNumber = pageIdx,
            ocrLanguage = lang,
            useAiVision = useAi
        )
    }
    val calibratePdfPageBoxes: (android.graphics.Bitmap, Int, String) -> Unit = { bmp, pageIdx, lang ->
        viewModel.calibratePdfPageBoxes(
            bitmap = bmp,
            pageNumber = pageIdx,
            ocrLanguage = lang
        )
    }
    val pdfNaturalScrollVerticalChange: (Boolean) -> Unit = viewModel::setPdfNaturalScrollVertical
    val ocrLanguageChange: (String) -> Unit = viewModel::setOcrLanguage
    val saveHighlight: (Int, Int, String, String, String, com.example.ui.theme.HighlightMarkStyle, Int?) -> Unit = { s, e, txt, note, color, markStyle, chIdx ->
        viewModel.addHighlight(s, e, txt, note, color, markStyle, chIdx)
    }
    val updateExistingHighlight: (String, String, String, com.example.ui.theme.HighlightMarkStyle?, Int?, Int?, String?) -> Unit = { id, note, color, markStyle, s, e, txt ->
        viewModel.updateHighlight(id, note, color, markStyle, s, e, txt)
    }
    val removeHighlightsInRange: (Int, Int, Int) -> Unit = viewModel::deleteHighlightsInRange
    val addBookmark: (String, String, Int, Int?) -> Unit = { title, snippet, offset, chIdx ->
        viewModel.addManualBookmark(title, snippet, offset, chIdx)
    }
    val openExternalReader: (Boolean) -> Unit = { preferPdf -> viewModel.openInExternalReader(preferPdf) }
}

@Composable
private fun rememberCurrentVoiceSignature(
    preferences: ReaderPreferences,
    audioState: com.example.engine.AudioPlaybackUiState,
    viewModel: LuminaViewModel
): com.example.engine.VoiceSignature = remember(
    preferences.ttsNeuralOfflineEnabled,
    preferences.ttsNeuralVoiceId,
    preferences.ttsNeuralDialogueVoiceId,
    preferences.ttsUseMicrosoftOnline,
    preferences.ttsOnlineBackend,
    preferences.msNarrationVoiceShortName,
    preferences.msDialogueVoiceShortName,
    preferences.ttsDialogueVoiceEnabled,
    preferences.ttsVoiceName,
    audioState.activeVoiceName,
    audioState.activeEnginePackage
) {
    viewModel.currentVoiceSignature()
}

@Composable
private fun rememberChapterRepeatActions(
    viewModel: LuminaViewModel
): com.example.engine.ChapterRepeatActions {
    val repeatState by viewModel.chapterRepeatState.collectAsStateWithLifecycle()
    return remember(repeatState, viewModel) {
        com.example.engine.ChapterRepeatActions(
            state = repeatState,
            onConfigure = viewModel::configureChapterRepeat,
            onClear = viewModel::clearChapterRepeat
        )
    }
}

@Composable
private fun rememberParagraphRepeatActions(
    viewModel: LuminaViewModel
): com.example.engine.ParagraphRepeatActions {
    val repeatState by viewModel.paragraphRepeatState.collectAsStateWithLifecycle()
    return remember(repeatState, viewModel) {
        com.example.engine.ParagraphRepeatActions(
            state = repeatState,
            onConfigure = viewModel::configureParagraphRepeat,
            onRepeatFromSelection = viewModel::repeatParagraphsFromSelection,
            onClear = viewModel::clearParagraphRepeat
        )
    }
}

@Composable
private fun SettingsTabHost(
    isSignedIn: Boolean,
    userEmail: String?,
    preferences: ReaderPreferences,
    audioState: com.example.engine.AudioPlaybackUiState,
    neuralVoiceActions: NeuralVoiceActions,
    translationVoiceActions: TranslationVoiceActions = TranslationVoiceActions(),
    activeBookCoverHex: String?,
    sleepTimerState: com.example.engine.SleepTimerUiState,
    aiTestState: com.example.ui.AiTaskState<String>,
    viewModel: LuminaViewModel,
    onRequestNotifPermission: () -> Unit,
    onRequestSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onOpenWebDavSync: () -> Unit = {},
    onExportJsonBackup: () -> Unit = {},
    onImportJsonBackup: () -> Unit = {},
    onOpenAppMenu: () -> Unit = {}
) {
    val totalOfflineAudioBytes by viewModel.totalOfflineAudioBytes.collectAsStateWithLifecycle()
    val lastBackupInfo by viewModel.lastBackupInfo.collectAsStateWithLifecycle()
    val pendingSettingsConflict by viewModel.pendingSettingsConflict.collectAsStateWithLifecycle()
    SettingsScreen(
        isSignedIn = isSignedIn,
        userEmail = userEmail,
        preferences = preferences,
        audioState = audioState,
        activeBookCoverHex = activeBookCoverHex,
        sleepTimerState = sleepTimerState,
        aiTestState = aiTestState,
        onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
        onSelectAccentColor = { accent -> viewModel.setAccentColor(accent) },
        onDefaultHighlightStyleChange = { style -> viewModel.setDefaultHighlightStyle(style) },
        onHighlightOpacityChange = { op -> viewModel.setHighlightOpacity(op) },
        onAddCustomHighlightColor = { name, hex -> viewModel.addCustomHighlightColor(name, hex) },
        onRemoveCustomHighlightColor = { id -> viewModel.removeCustomHighlightColor(id) },
        onReadingModeChange = { mode -> viewModel.setReadingMode(mode) },
        onReaderLayoutStyleChange = { style -> viewModel.setReaderLayoutStyle(style) },
        onAppTabPositionChange = { pos -> viewModel.setAppTabPosition(pos) },
        onAppIconPackChange = { pack -> viewModel.setAppIconPack(pack) },
        onAppBrandIconStyleChange = { style -> viewModel.setAppBrandIconStyle(style) },
        onPlayerVisualStyleChange = { style -> viewModel.setPlayerVisualStyle(style) },
        onAutoHideTabsOnReadChange = { hide -> viewModel.setAutoHideTabsOnRead(hide) },
        onRememberLastLocationChange = { enabled -> viewModel.setRememberLastLocation(enabled) },
        onTapWordQuickMenuChange = { enabled -> viewModel.setTapWordQuickMenuEnabled(enabled) },
        onShowPageFrameChange = { show -> viewModel.setShowPageFrame(show) },
        onKeepScreenOnWhileReadingChange = { enabled -> viewModel.setKeepScreenOnWhileReading(enabled) },
        onSelectFont = { font -> viewModel.setFontOption(font) },
        onUiFontOptionChange = { font -> viewModel.setUiFontOption(font) },
        onUiFontScaleChange = { scale -> viewModel.setUiFontScale(scale) },
        onUiIconScaleChange = { scale -> viewModel.setUiIconScale(scale) },
        onTextAlignChange = { align -> viewModel.setTextAlign(align) },
        onFontSizeChange = { size -> viewModel.setFontSize(size) },
        onLineHeightChange = { lh -> viewModel.setLineHeight(lh) },
        onLetterSpacingChange = { sp -> viewModel.setLetterSpacing(sp) },
        onParagraphSpacingChange = { dp -> viewModel.setParagraphSpacing(dp) },
        onHorizontalPaddingChange = { dp -> viewModel.setHorizontalPadding(dp) },
        onBoldTextChange = { bold -> viewModel.setBoldText(bold) },
        onAutoScrollSpeedChange = { speed -> viewModel.setAutoScrollSpeed(speed) },
        onAudioNarrationModeChange = viewModel::setAudioNarrationMode,
        onTranslationDisplayModeChange = viewModel::setTranslationDisplayMode,
        onTranslationLangChange = { lang -> viewModel.setTranslationLanguage(lang) },
        onAiProviderChange = { provider -> viewModel.setAiProvider(provider) },
        onAiApiKeyChange = { provider, key -> viewModel.setAiApiKey(provider, key) },
        onAddGeminiApiKey = { label, key -> viewModel.addGeminiApiKey(label, key) },
        onSelectActiveGeminiApiKey = { entryId -> viewModel.selectActiveGeminiApiKey(entryId) },
        onRemoveGeminiApiKey = { entryId -> viewModel.removeGeminiApiKey(entryId) },
        onAiModelChange = { provider, model -> viewModel.setAiModelOverride(provider, model) },
        onAiCustomBaseUrlChange = { url -> viewModel.setAiCustomBaseUrl(url) },
        onTestAiConnection = { viewModel.testAiConnection() },
        onLibraryLayoutChange = { mode -> viewModel.setLibraryLayoutMode(mode) },
        onLibraryGridColumnsChange = { cols -> viewModel.setLibraryGridColumns(cols) },
        onHomeTitleChange = { title -> viewModel.setHomeTitle(title) },
        onToggleShowHeroOnHome = { show -> viewModel.setShowHeroOnHome(show) },
        onToggleShowHomeStatsBar = { show -> viewModel.setShowHomeStatsBar(show) },
        onToggleShowHomeSearchBar = { show -> viewModel.setShowHomeSearchBar(show) },
        onToggleShowHomeFilterChips = { show -> viewModel.setShowHomeFilterChips(show) },
        onMoveHomeSection = { sec, delta -> viewModel.moveHomeSection(sec, delta) },
        onResetHomeCustomization = { viewModel.resetHomeCustomization() },
        onToggleShowProgressOnCovers = { show -> viewModel.setShowProgressOnCovers(show) },
        onAudiobookPlayerModeChange = { enabled -> viewModel.setAudiobookPlayerMode(enabled) },
        onAudiobookPlayerLayoutChange = { layout -> viewModel.setAudiobookPlayerLayout(layout) },
        onAudiobookPlayerShowTextChange = { show -> viewModel.setAudiobookPlayerShowText(show) },
        onShowMiniPlayerOutsideReaderChange = { show -> viewModel.setShowMiniPlayerOutsideReader(show) },
        onAutoCheckFicsChange = { enabled -> viewModel.setAutoCheckFicsOnStartup(enabled) },
        onAutoOrganizeChange = { enabled -> viewModel.setAutoOrganizeOnImport(enabled) },
        onSwitchTtsEngine = { pkg -> viewModel.switchTtsEngine(pkg) },
        onSelectTtsVoice = { voice -> viewModel.selectTtsVoice(voice) },
        onTtsUseMicrosoftOnlineChange = { useMs -> viewModel.setTtsUseMicrosoftOnline(useMs) },
        onTtsOnlineBackendChange = { backend -> viewModel.setTtsOnlineBackend(backend) },
        onTtsNeuralOfflineChange = { enabled -> viewModel.setTtsNeuralOfflineEnabled(enabled) },
        neuralVoiceActions = neuralVoiceActions,
        translationVoiceActions = translationVoiceActions,
        onSelectMsNarrationVoice = { shortName -> viewModel.setMsNarrationVoice(shortName) },
        onSelectMsDialogueVoice = { shortName -> viewModel.setMsDialogueVoice(shortName) },
        onTtsDialogueVoiceEnabledChange = { enabled -> viewModel.setTtsDialogueVoiceEnabled(enabled) },
        onSelectAndroidDialogueVoice = { voiceName -> viewModel.setAndroidDialogueVoice(voiceName) },
        onRefreshMsVoices = { viewModel.refreshMicrosoftVoices() },
        onPreviewVoice = { isDialogue -> viewModel.previewTtsVoice(isDialogue) },
        onPreviewMsVoice = { shortName, displayName -> viewModel.previewMsVoice(shortName, displayName) },
        onSpeechRateChange = { rate -> viewModel.setTtsRate(rate) },
        onPitchChange = { pitch -> viewModel.setTtsPitch(pitch) },
        onTtsNotificationChange = { enabled -> viewModel.setTtsNotificationEnabled(enabled) },
        onTtsReadFiguresAndTablesChange = { enabled -> viewModel.setTtsReadFiguresAndTables(enabled) },
        onTtsVoiceQualityChange = { quality -> viewModel.setTtsVoiceQuality(quality) },
        onTtsExpressivenessChange = { expr -> viewModel.setTtsExpressiveness(expr) },
        onTtsSentencePauseMsChange = { pauseMs -> viewModel.setTtsSentencePauseMs(pauseMs) },
        onTtsPreloadChaptersChange = { enabled ->
            if (enabled) onRequestNotifPermission()
            viewModel.setTtsPreloadChapters(enabled)
        },
        onTtsPrefetchThreadsChange = { threads -> viewModel.setTtsPrefetchThreads(threads) },
        onTtsFocusLockAutoEnabledChange = { enabled -> viewModel.setTtsFocusLockAutoEnabled(enabled) },
        onTtsFocusLockTimeoutSecChange = { sec -> viewModel.setTtsFocusLockTimeoutSec(sec) },
        onTtsFocusLockDimScreenChange = { enabled -> viewModel.setTtsFocusLockDimScreen(enabled) },
        totalOfflineAudioBytes = totalOfflineAudioBytes,
        onOfflineAudioRetentionDaysChange = { days -> viewModel.setOfflineAudioRetentionDays(days) },
        onPreferLiveVoiceOnMismatchChange = { enabled -> viewModel.setPreferLiveVoiceOnMismatch(enabled) },
        onClearAllOfflineAudio = { viewModel.deleteAllOfflineAudio() },
        onUpsertPronunciationRule = { orig, repl, mc, editId ->
            viewModel.upsertPronunciationRule(orig, repl, mc, editId)
        },
        onRemovePronunciationRule = { id -> viewModel.removePronunciationRule(id) },
        onPreviewPronunciation = { sample -> viewModel.previewPronunciation(sample) },
        onStartSleepMinutes = { mins -> viewModel.startSleepTimerMinutes(mins) },
        onStartSleepChapters = { chs -> viewModel.startSleepTimerChapters(chs) },
        onCancelSleepTimer = { viewModel.cancelSleepTimer() },
        onPreferredTranslatorEngineChange = { eng -> viewModel.setPreferredTranslatorEngine(eng) },
        onPreferredWordTranslatorEngineChange = { eng -> viewModel.setPreferredWordTranslatorEngine(eng) },
        onBilingualAutoVoiceChange = { enabled -> viewModel.setBilingualAutoVoice(enabled) },
        onAddSkippedTtsWord = { word -> viewModel.addSkippedTtsWord(word) },
        onRemoveSkippedTtsWord = { word -> viewModel.removeSkippedTtsWord(word) },
        onClearSkippedTtsWords = { viewModel.clearSkippedTtsWords() },
        onCloudSyncBooksChange = { enabled -> viewModel.setCloudSyncBooksEnabled(enabled) },
        onCloudSyncProgressChange = { enabled -> viewModel.setCloudSyncProgressEnabled(enabled) },
        onCloudSyncHighlightsChange = { enabled -> viewModel.setCloudSyncHighlightsEnabled(enabled) },
        onCloudSyncHistoryChange = { enabled -> viewModel.setCloudSyncHistoryEnabled(enabled) },
        onCloudSyncSettingsChange = { enabled -> viewModel.setCloudSyncSettingsEnabled(enabled) },
        lastBackupInfo = lastBackupInfo,
        pendingSettingsConflict = pendingSettingsConflict,
        onKeepLocalSettingsConflict = { viewModel.keepLocalSettingsConflict() },
        onUseCloudSettingsConflict = { viewModel.useCloudSettingsConflict() },
        onSignInClick = onRequestSignIn,
        onSignOut = onSignOut,
        onDeleteAccount = onDeleteAccount,
        onOpenWebDavSync = onOpenWebDavSync,
        onExportJsonBackup = onExportJsonBackup,
        onImportJsonBackup = onImportJsonBackup,
        onOpenAppMenu = onOpenAppMenu
    )
}
