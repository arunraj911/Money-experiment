package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ads.RewardedAdManager
import com.example.auth.onGoogleSignInClicked
import com.example.auth.signOut
import com.example.data.LocalUsageStore
import com.example.data.TaskPulseRepository
import com.example.data.UiState
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class MainDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    EARN(R.string.nav_earn, Icons.Rounded.Bolt, Icons.Outlined.Bolt, "nav_earn"),
    WATCH(R.string.nav_watch, Icons.Rounded.OndemandVideo, Icons.Outlined.OndemandVideo, "nav_watch"),
    WALLET(R.string.nav_wallet, Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, "nav_wallet"),
    SETTINGS(R.string.nav_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    currentUserId: String?,
    userEmail: String,
    onSignedIn: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val vmKey = currentUserId ?: "guest"
    val vm: TaskPulseViewModel = viewModel(
        key = vmKey,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                TaskPulseViewModel(
                    repository = TaskPulseRepository(db),
                    localStore = LocalUsageStore(app),
                    adManager = RewardedAdManager(app),
                    currentUserId = currentUserId,
                )
            }
        },
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val submissionsState by vm.submissionsState.collectAsStateWithLifecycle()
    val payoutsState by vm.payoutsState.collectAsStateWithLifecycle()
    val adEventsState by vm.adEventsState.collectAsStateWithLifecycle()
    val adState by vm.adState.collectAsStateWithLifecycle()
    val localSnapshot by vm.localSnapshot.collectAsStateWithLifecycle()
    val filteredTasks by vm.filteredTasks.collectAsStateWithLifecycle()
    val selectedCategory by vm.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val earningsSummary by vm.earningsSummary.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val isSyncing by vm.isSyncing.collectAsStateWithLifecycle()

    var destination by remember { mutableStateOf(MainDestination.EARN) }
    var showSignInSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = destination != MainDestination.EARN) {
        destination = MainDestination.EARN
    }

    LaunchedEffect(vm) {
        vm.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    val profile = (profileState as? UiState.Success)?.data
    val currencyCode = profile?.payoutCurrency ?: "USD"

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = when (destination) {
                                MainDestination.EARN -> stringResource(R.string.app_name)
                                MainDestination.WATCH -> stringResource(R.string.nav_watch)
                                MainDestination.WALLET -> stringResource(R.string.nav_wallet)
                                MainDestination.SETTINGS -> stringResource(R.string.nav_settings)
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                    ) {
                        MainDestination.entries.forEach { item ->
                            val selected = destination == item
                            NavigationBarItem(
                                selected = selected,
                                onClick = { destination = item },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes),
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        MainDestination.entries.forEach { item ->
                            val selected = destination == item
                            NavigationRailItem(
                                selected = selected,
                                onClick = { destination = item },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes),
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                    ) {
                        when (destination) {
                            MainDestination.EARN -> EarnScreen(
                                summary = earningsSummary,
                                tasks = filteredTasks,
                                selectedCategory = selectedCategory,
                                searchQuery = searchQuery,
                                currencyCode = currencyCode,
                                isBusy = isBusy,
                                onCategorySelected = vm::selectCategory,
                                onSearchQueryChanged = vm::updateSearchQuery,
                                onSubmitTask = vm::submitTaskProof,
                                onOpenWallet = { destination = MainDestination.WALLET },
                            )
                            MainDestination.WATCH -> WatchToEarnScreen(
                                summary = earningsSummary,
                                localSnapshot = localSnapshot,
                                adEventsState = adEventsState,
                                adState = adState,
                                adMode = vm.adManager.adMode,
                                currencyCode = currencyCode,
                                isSignedIn = vm.isSignedIn,
                                onRetryLoadAd = { vm.adManager.loadAd() },
                                onWatchAdClicked = { onEarned, onErr ->
                                    vm.adManager.showAd(
                                        context = context,
                                        onRewardEarned = onEarned,
                                        onError = onErr,
                                    )
                                },
                                onRewardEarned = vm::recordCompletedAdWatch,
                                onAdError = vm::showEventMessage,
                                onRequestSignIn = { showSignInSheet = true },
                            )
                            MainDestination.WALLET -> WalletScreen(
                                isSignedIn = vm.isSignedIn,
                                profile = profile,
                                summary = earningsSummary,
                                submissionsState = submissionsState,
                                payoutsState = payoutsState,
                                isBusy = isBusy,
                                onQueuePayout = vm::queuePayPalPayout,
                                onCancelPayout = vm::cancelPayout,
                                onWithdrawSubmission = vm::withdrawSubmission,
                                onRequestSignIn = { showSignInSheet = true },
                                onOpenSettings = { destination = MainDestination.SETTINGS },
                            )
                            MainDestination.SETTINGS -> SettingsScreen(
                                isSignedIn = vm.isSignedIn,
                                profile = profile,
                                userEmail = userEmail,
                                localSnapshot = localSnapshot,
                                isBusy = isBusy,
                                isSyncing = isSyncing,
                                onSaveSettings = { name, paypal, curr, url ->
                                    vm.savePayoutSettings(name, paypal, curr, url)
                                },
                                onBackupNow = { vm.backupLocalDataNow(silent = false) },
                                onRequestSignIn = { showSignInSheet = true },
                                onCopiedBlueprint = {
                                    scope.launch {
                                        snackbarHostState.showSnackbar("PayPal API blueprint copied.")
                                    }
                                },
                                onSignOut = {
                                    signOut(
                                        credentialManager = credentialManager,
                                        scope = scope,
                                        onSignOutComplete = onSignedOut,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSignInSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        BackHandler { showSignInSheet = false }
        ModalBottomSheet(
            onDismissRequest = { showSignInSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            WithdrawSignInSheet(
                credentialManager = credentialManager,
                onDismiss = { showSignInSheet = false },
                onAuthSuccess = {
                    showSignInSheet = false
                    onSignedIn()
                },
            )
        }
    }
}

@Composable
private fun WithdrawSignInSheet(
    credentialManager: CredentialManager,
    onDismiss: () -> Unit,
    onAuthSuccess: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.sign_in_withdraw_title),
                style = MaterialTheme.typography.titleLarge,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_sign_in_sheet_button"),
            ) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Close sign-in prompt")
            }
        }

        Text(
            text = stringResource(R.string.sign_in_withdraw_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (errorMsg != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        Button(
            onClick = {
                errorMsg = null
                isLoading = true
                onGoogleSignInClicked(
                    context = context,
                    credentialManager = credentialManager,
                    scope = scope,
                    onAuthSuccess = {
                        isLoading = false
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        isLoading = false
                        errorMsg = msg
                    },
                    onAuthCancelled = {
                        isLoading = false
                    },
                )
            },
            enabled = !isLoading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("sheet_google_sign_in_button"),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Signing in...")
            } else {
                Text(
                    text = stringResource(R.string.auth_sign_in_google),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}
