package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.LocalBackupSnapshot
import com.example.data.SupportedCurrency
import com.example.data.TaskPulseRepository
import com.example.data.UserProfile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PAYPAL_SERVER_BLUEPRINT = """
POST https://api-m.paypal.com/v1/payments/payouts
Authorization: Bearer <SERVER_OAUTH_ACCESS_TOKEN>
{
  "sender_batch_header": {
    "sender_batch_id": "TP_BATCH_ID",
    "email_subject": "Your TaskPulse payout has arrived"
  },
  "items": [{
    "recipient_type": "EMAIL",
    "amount": { "value": "5.00", "currency": "USD" },
    "receiver": "member@example.com"
  }]
}
""".trimIndent()

@Composable
fun SettingsScreen(
    isSignedIn: Boolean,
    profile: UserProfile?,
    userEmail: String,
    localSnapshot: LocalBackupSnapshot,
    isBusy: Boolean,
    isSyncing: Boolean,
    onSaveSettings: (String, String, String, String) -> Unit,
    onBackupNow: () -> Unit,
    onRequestSignIn: () -> Unit,
    onCopiedBlueprint: () -> Unit,
    onSignOut: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current

    var displayName by remember { mutableStateOf(profile?.displayName.orEmpty()) }
    var paypalEmail by remember { mutableStateOf(profile?.paypalEmail.orEmpty()) }
    var currency by remember { mutableStateOf(profile?.payoutCurrency ?: "USD") }
    var backendUrl by remember { mutableStateOf(profile?.payoutBackendUrl.orEmpty()) }

    LaunchedEffect(profile?.updatedAt, profile?.userId) {
        if (profile != null) {
            displayName = profile.displayName
            paypalEmail = profile.paypalEmail
            currency = profile.payoutCurrency
            backendUrl = profile.payoutBackendUrl
        }
    }

    val emailInvalid = paypalEmail.isNotBlank() && !TaskPulseRepository.isValidEmail(paypalEmail.trim())
    val urlInvalid = backendUrl.isNotBlank() && !TaskPulseRepository.isValidHttpsUrl(backendUrl.trim())
    val canSave = isSignedIn && !isBusy && displayName.trim().length in 1..60 && !emailInvalid && !urlInvalid
    val pendingSyncCount = localSnapshot.unsyncedSubmissionIds.size + localSnapshot.unsyncedAdEventIds.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(52.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (isSignedIn) {
                                        (displayName.firstOrNull() ?: userEmail.firstOrNull() ?: 'T')
                                            .uppercaseChar().toString()
                                    } else {
                                        "G"
                                    },
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSignedIn) displayName.ifBlank { "TaskPulse Member" }
                                else "Guest Session",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (isSignedIn) userEmail.ifBlank { "Signed in with Google" }
                                else "Data saved locally · Sign in to back up & withdraw",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (!isSignedIn) {
                        Button(
                            onClick = onRequestSignIn,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("settings_sign_in_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign in with Google to Back Up")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Analytics,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Usage Statistics & Backup",
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        if (isSignedIn && pendingSyncCount == 0) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Backed up",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatChip("Sessions", "${localSnapshot.totalSessions}", Modifier.weight(1f))
                        StatChip("Ads Watched", "${localSnapshot.totalAdsWatched}", Modifier.weight(1f))
                        StatChip("Streak", "${localSnapshot.streakDays}d", Modifier.weight(1f))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatChip("Active Time", formatMinutes(localSnapshot.totalUsageSeconds), Modifier.weight(1f))
                        StatChip("Ad Watch Time", formatMinutes(localSnapshot.totalAdSeconds), Modifier.weight(1f))
                        StatChip("Pending Sync", "$pendingSyncCount", Modifier.weight(1f))
                    }

                    val syncText = if (localSnapshot.lastSyncedAtMillis > 0L) {
                        "Last cloud backup: ${
                            SimpleDateFormat("MMM d, HH:mm", Locale.US)
                                .format(Date(localSnapshot.lastSyncedAtMillis))
                        }"
                    } else {
                        "Not backed up to cloud yet."
                    }
                    Text(
                        text = syncText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (isSignedIn) {
                        OutlinedButton(
                            onClick = onBackupNow,
                            enabled = !isSyncing,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("backup_now_button"),
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.CloudUpload,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isSyncing) "Backing up..." else "Back Up Usage Stats Now")
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = "Payout Profile",
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { if (it.length <= 60) displayName = it },
                        label = { Text("Display name") },
                        enabled = isSignedIn,
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_name_input"),
                    )

                    OutlinedTextField(
                        value = paypalEmail,
                        onValueChange = { paypalEmail = it },
                        label = { Text("PayPal payout email") },
                        placeholder = { Text("you@example.com") },
                        enabled = isSignedIn,
                        isError = emailInvalid,
                        supportingText = if (emailInvalid) {
                            { Text("Enter a valid email address.") }
                        } else null,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_paypal_email_input"),
                    )

                    Text(
                        text = "Preferred currency",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SupportedCurrency.entries.forEach { item ->
                            FilterChip(
                                selected = currency == item.code,
                                onClick = { if (isSignedIn) currency = item.code },
                                enabled = isSignedIn,
                                label = { Text(item.code) },
                                modifier = Modifier.testTag("settings_currency_${item.code.lowercase()}"),
                            )
                        }
                    }

                    OutlinedTextField(
                        value = backendUrl,
                        onValueChange = { backendUrl = it },
                        label = { Text("Self-hosted payout webhook (HTTPS)") },
                        placeholder = { Text("https://api.yourdomain.com/payouts") },
                        enabled = isSignedIn,
                        isError = urlInvalid,
                        supportingText = {
                            Text(
                                if (urlInvalid) "Must start with https:// and contain no spaces."
                                else if (isSignedIn) "Optional. Connect your server-side PayPal Payouts worker."
                                else "Sign in with Google to configure payout settings.",
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_backend_url_input"),
                    )

                    Button(
                        onClick = { onSaveSettings(displayName, paypalEmail, currency, backendUrl) },
                        enabled = canSave,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_settings_button"),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(imageVector = Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = stringResource(R.string.save))
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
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
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Code,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.paypal_setup_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        IconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(PAYPAL_SERVER_BLUEPRINT))
                                onCopiedBlueprint()
                            },
                            modifier = Modifier.testTag("copy_blueprint_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy PayPal API blueprint",
                            )
                        }
                    }

                    Text(
                        text = "Never store PayPal client secrets inside an Android APK. Deploy a server worker using Firebase Admin SDK + PayPal Business OAuth credentials to verify submissions, confirm AdMob SSV callbacks, and dispatch payouts:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(12.dp),
                    ) {
                        Text(
                            text = PAYPAL_SERVER_BLUEPRINT,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Security protections active: Google Sign-In gating for withdrawals and cloud backup, server-only verified balances, immutable task/ad logs, and HTTPS-only webhook validation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        if (isSignedIn) {
            item {
                OutlinedButton(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("sign_out_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.sign_out))
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun StatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = value, style = MaterialTheme.typography.titleSmall)
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatMinutes(seconds: Long): String {
    val mins = seconds / 60L
    val remSec = seconds % 60L
    return when {
        mins >= 60L -> "${mins / 60L}h ${mins % 60L}m"
        mins > 0L -> "${mins}m"
        else -> "${remSec}s"
    }
}
