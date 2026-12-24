package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.EarningsSummary
import com.example.data.PayoutRequest
import com.example.data.PayoutStatus
import com.example.data.SubmissionStatus
import com.example.data.SupportedCurrency
import com.example.data.TaskPulseRepository
import com.example.data.TaskSubmission
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.formatCents
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    isSignedIn: Boolean,
    profile: UserProfile?,
    summary: EarningsSummary,
    submissionsState: UiState<List<TaskSubmission>>,
    payoutsState: UiState<List<PayoutRequest>>,
    isBusy: Boolean,
    onQueuePayout: (String, String, String, String, (Boolean) -> Unit) -> Unit,
    onCancelPayout: (String) -> Unit,
    onWithdrawSubmission: (String) -> Unit,
    onRequestSignIn: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showPayoutSheet by remember { mutableStateOf(false) }
    val currency = profile?.payoutCurrency ?: "USD"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BalanceMetricCard(
                    label = "Verified Available",
                    amount = formatCents(summary.availableCents, currency),
                    hint = "Server-approved",
                    isPrimary = true,
                    modifier = Modifier.weight(1f),
                )
                BalanceMetricCard(
                    label = "Pending Review",
                    amount = formatCents(summary.combinedPendingCents, currency),
                    hint = "${summary.pendingTaskCount} tasks · ${summary.totalAdsWatched} ads",
                    isPrimary = false,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Payments,
                                contentDescription = "PayPal destination",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                            Column {
                                Text(
                                    text = "PayPal Payouts",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = if (!isSignedIn) {
                                        "Sign in required to withdraw & back up"
                                    } else {
                                        profile?.paypalEmail?.takeIf { it.isNotBlank() }
                                            ?: "No PayPal email linked yet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        TextButton(
                            onClick = if (isSignedIn) onOpenSettings else onRequestSignIn,
                            modifier = Modifier.testTag("edit_paypal_link_button"),
                        ) {
                            Text(
                                when {
                                    !isSignedIn -> "Sign in"
                                    profile?.paypalEmail.isNullOrBlank() -> "Link"
                                    else -> "Edit"
                                }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isSignedIn) showPayoutSheet = true else onRequestSignIn()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("open_payout_sheet_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isSignedIn) stringResource(R.string.queue_payout)
                            else "Sign in to Withdraw",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        )
                    }

                    Text(
                        text = if (isSignedIn) {
                            "Minimum $5.00. Requests stay Awaiting Backend until your funded PayPal Business server fulfills them."
                        } else {
                            "Browse tasks and watch ads freely as a guest. Google Sign-In is only needed to back up your stats and request PayPal withdrawals."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Payout backend notice",
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.backend_notice_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            PrimaryTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background,
            ) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Payout Queue") },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("wallet_tab_payouts"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Task Proof") },
                    icon = { Icon(Icons.Rounded.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("wallet_tab_submissions"),
                )
            }
        }

        if (selectedTab == 0) {
            when (payoutsState) {
                is UiState.Loading -> item { LoadingRow("Loading payout requests...") }
                is UiState.Error -> item { ErrorBanner(payoutsState.message) }
                is UiState.Success -> {
                    val itemsList = payoutsState.data
                    if (itemsList.isEmpty()) {
                        item {
                            WalletEmptyState(
                                title = "No payout requests yet",
                                subtitle = "Link your PayPal email and queue a request ($5.00 min) to track it here.",
                            )
                        }
                    } else {
                        items(itemsList, key = { it.id }) { payout ->
                            PayoutHistoryCard(
                                payout = payout,
                                isBusy = isBusy,
                                onCancel = { onCancelPayout(payout.id) },
                            )
                        }
                    }
                }
            }
        } else {
            when (submissionsState) {
                is UiState.Loading -> item { LoadingRow("Loading task submissions...") }
                is UiState.Error -> item { ErrorBanner(submissionsState.message) }
                is UiState.Success -> {
                    val list = submissionsState.data
                    if (list.isEmpty()) {
                        item {
                            WalletEmptyState(
                                title = "No completed tasks yet",
                                subtitle = "Submit a micro-task from the Earn tab to see verification receipts here.",
                            )
                        }
                    } else {
                        items(list, key = { it.id }) { submission ->
                            SubmissionCard(
                                submission = submission,
                                currencyCode = currency,
                                isBusy = isBusy,
                                onWithdraw = { onWithdrawSubmission(submission.id) },
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showPayoutSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        BackHandler { showPayoutSheet = false }
        ModalBottomSheet(
            onDismissRequest = { showPayoutSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            QueuePayoutSheet(
                initialEmail = profile?.paypalEmail.orEmpty(),
                initialCurrency = currency,
                isBusy = isBusy,
                onDismiss = { showPayoutSheet = false },
                onSubmit = { email, amount, selectedCurrency, note ->
                    onQueuePayout(email, amount, selectedCurrency, note) { success ->
                        if (success) showPayoutSheet = false
                    }
                },
            )
        }
    }
}

@Composable
private fun BalanceMetricCard(
    label: String,
    amount: String,
    hint: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (isPrimary) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (isPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.headlineMedium,
                color = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PayoutHistoryCard(
    payout: PayoutRequest,
    isBusy: Boolean,
    onCancel: () -> Unit,
) {
    val status = PayoutStatus.fromRaw(payout.status)
    val badgeBg = when (status) {
        PayoutStatus.PAID -> MaterialTheme.colorScheme.primaryContainer
        PayoutStatus.AWAITING_BACKEND, PayoutStatus.PROCESSING -> MaterialTheme.colorScheme.tertiaryContainer
        PayoutStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant
    }
    val badgeFg = when (status) {
        PayoutStatus.PAID -> MaterialTheme.colorScheme.onPrimaryContainer
        PayoutStatus.AWAITING_BACKEND, PayoutStatus.PROCESSING -> MaterialTheme.colorScheme.onTertiaryContainer
        PayoutStatus.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatCents(payout.amountCents, payout.currency),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = payout.paypalEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            if (payout.note.isNotBlank()) {
                Text(
                    text = payout.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Ref ${payout.batchReference} · ${formatTimestamp(payout.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (status == PayoutStatus.AWAITING_BACKEND) {
                    TextButton(
                        onClick = onCancel,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("cancel_payout_${payout.id}"),
                    ) {
                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun SubmissionCard(
    submission: TaskSubmission,
    currencyCode: String,
    isBusy: Boolean,
    onWithdraw: () -> Unit,
) {
    val status = SubmissionStatus.fromRaw(submission.status)
    val badgeBg = when (status) {
        SubmissionStatus.APPROVED -> MaterialTheme.colorScheme.primaryContainer
        SubmissionStatus.PENDING_REVIEW -> MaterialTheme.colorScheme.tertiaryContainer
        SubmissionStatus.REJECTED -> MaterialTheme.colorScheme.errorContainer
    }
    val badgeFg = when (status) {
        SubmissionStatus.APPROVED -> MaterialTheme.colorScheme.onPrimaryContainer
        SubmissionStatus.PENDING_REVIEW -> MaterialTheme.colorScheme.onTertiaryContainer
        SubmissionStatus.REJECTED -> MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = submission.taskTitle,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "+${formatCents(submission.rewardCents, currencyCode)} · Quality ${submission.qualityScore}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            Text(
                text = submission.summaryNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = formatTimestamp(submission.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (status == SubmissionStatus.PENDING_REVIEW) {
                    IconButton(
                        onClick = onWithdraw,
                        enabled = !isBusy,
                        modifier = Modifier.testTag("withdraw_submission_${submission.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Withdraw pending submission",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletEmptyState(title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_payout_empty)
            } else {
                null
            }
            AsyncImage(
                model = R.drawable.img_payout_empty,
                contentDescription = "Empty wallet illustration",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(0.7f)
                    .aspectRatio(4f / 3f)
                    .clip(RoundedCornerShape(16.dp)),
            )
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QueuePayoutSheet(
    initialEmail: String,
    initialCurrency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit,
) {
    var paypalEmail by remember { mutableStateOf(initialEmail) }
    var amountText by remember { mutableStateOf("5.00") }
    var selectedCurrency by remember { mutableStateOf(initialCurrency) }
    var note by remember { mutableStateOf("") }

    val parsedAmount = amountText.trim().replace(",", ".").toDoubleOrNull()
    val validAmount = parsedAmount != null && parsedAmount >= 5.0 && parsedAmount <= 500.0
    val validEmail = TaskPulseRepository.isValidEmail(paypalEmail.trim())

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.queue_payout),
                style = MaterialTheme.typography.titleLarge,
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_payout_sheet_button"),
            ) {
                Icon(imageVector = Icons.Rounded.Close, contentDescription = "Close payout form")
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "This records a queued payout intent (Awaiting Backend). No live funds leave PayPal until your funded server executes the PayPal Payouts API.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(12.dp),
            )
        }

        OutlinedTextField(
            value = paypalEmail,
            onValueChange = { paypalEmail = it },
            label = { Text("PayPal email address") },
            placeholder = { Text("you@example.com") },
            singleLine = true,
            isError = paypalEmail.isNotBlank() && !validEmail,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("payout_email_input"),
        )

        OutlinedTextField(
            value = amountText,
            onValueChange = { amountText = it },
            label = { Text("Amount ($5.00 – $500.00)") },
            singleLine = true,
            isError = amountText.isNotBlank() && !validAmount,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("payout_amount_input"),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SupportedCurrency.entries.forEach { currency ->
                FilterChip(
                    selected = selectedCurrency == currency.code,
                    onClick = { selectedCurrency = currency.code },
                    label = { Text(currency.code) },
                    modifier = Modifier.testTag("currency_chip_${currency.code.lowercase()}"),
                )
            }
        }

        OutlinedTextField(
            value = note,
            onValueChange = { if (it.length <= 160) note = it },
            label = { Text("Optional memo") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("payout_note_input"),
        )

        Button(
            onClick = { onSubmit(paypalEmail, amountText, selectedCurrency, note) },
            enabled = !isBusy && validEmail && validAmount,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("confirm_queue_payout_button"),
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onSecondary,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(
                    text = "Submit Payout Request",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun LoadingRow(label: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(14.dp),
        )
    }
}

private fun formatTimestamp(timestamp: Timestamp?): String {
    val date = timestamp?.toDate() ?: return "Just now"
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    return formatter.format(date)
}
