package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.BackupEnvelopeType
import com.example.data.BackupImportMode
import com.example.model.BackupVaultDialogMode
import com.example.ui.theme.LocalSectionTheme
import com.example.ui.theme.ObsidianBackground
import java.util.Locale

private val VaultDialogShape = RoundedCornerShape(32.dp)

@Composable
fun BackupVaultModal(
    dialogMode: BackupVaultDialogMode?,
    envelopeType: BackupEnvelopeType,
    fileSizeBytes: Long,
    importMode: BackupImportMode,
    wrongPassword: Boolean,
    isProcessing: Boolean,
    totalCardsCount: Int,
    isHinglish: Boolean,
    onSelectImportMode: (BackupImportMode) -> Unit,
    onConfirmExport: (String) -> Unit,
    onConfirmImport: (String) -> Unit,
    onPasswordChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    val isOpen = dialogMode != null
    BackHandler(enabled = isOpen && !isProcessing) {
        onDismiss()
    }

    var passwordText by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    LaunchedEffect(dialogMode) {
        passwordText = ""
        showPassword = false
    }

    val sectionTheme = LocalSectionTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(27f),
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianBackground.copy(alpha = sectionTheme.backdropScrimAlpha))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { if (!isProcessing) onDismiss() }
                    )
                    .testTag("backup_vault_backdrop")
            )
        }

        AnimatedVisibility(
            visible = isOpen,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f)
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .clip(VaultDialogShape)
                    .background(sectionTheme.panelBg)
                    .border(
                        width = 1.dp,
                        color = sectionTheme.accentTint.copy(alpha = 0.28f),
                        shape = VaultDialogShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
                    .testTag("backup_vault_modal"),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with security shield & close button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(sectionTheme.accentTint.copy(alpha = 0.14f))
                            .border(1.dp, sectionTheme.accentTint.copy(alpha = 0.35f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = sectionTheme.accentTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "AES-256-GCM • SHA-256",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.accentTint
                        )
                    }

                    IconButton(
                        onClick = { if (!isProcessing) onDismiss() },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(sectionTheme.surfaceElevated)
                            .testTag("vault_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_vault_close),
                            tint = sectionTheme.primaryText
                        )
                    }
                }

                if (dialogMode == BackupVaultDialogMode.EXPORT) {
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.vault_export_title_hi else R.string.vault_export_title
                        ),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.primaryText
                    )
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.vault_export_desc_hi else R.string.vault_export_desc
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = sectionTheme.secondaryText
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(sectionTheme.surfaceElevated)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isHinglish) "5 Sections + Profile + Settings" else "5 Sections + Profile + Settings",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = sectionTheme.primaryText
                        )
                        Text(
                            text = "$totalCardsCount Cards",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.accentTint
                        )
                    }

                    VaultPasswordField(
                        value = passwordText,
                        onValueChange = { passwordText = it },
                        showPassword = showPassword,
                        onToggleVisibility = { showPassword = !showPassword },
                        label = stringResource(
                            if (isHinglish) R.string.vault_password_label_hi else R.string.vault_password_label
                        ),
                        placeholder = stringResource(
                            if (isHinglish) R.string.vault_password_hint_hi else R.string.vault_password_hint
                        ),
                        isError = false,
                        enabled = !isProcessing,
                        onDone = { onConfirmExport(passwordText.trim()) }
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    VaultActionButton(
                        label = stringResource(
                            if (isHinglish) R.string.vault_export_cta_hi else R.string.vault_export_cta
                        ),
                        isLoading = isProcessing,
                        enabled = !isProcessing,
                        testTag = "vault_confirm_export_button",
                        onClick = { onConfirmExport(passwordText.trim()) }
                    )
                } else if (dialogMode == BackupVaultDialogMode.IMPORT) {
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.vault_import_title_hi else R.string.vault_import_title
                        ),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = sectionTheme.primaryText
                    )

                    // Envelope type + file size pill
                    val envelopeLabel = when (envelopeType) {
                        BackupEnvelopeType.ENCRYPTED_PASSWORD -> stringResource(R.string.vault_badge_locked)
                        BackupEnvelopeType.ENCRYPTED_APP_KEY -> stringResource(R.string.vault_badge_app_encrypted)
                        BackupEnvelopeType.LEGACY_ZIP -> stringResource(R.string.vault_badge_legacy_zip)
                        BackupEnvelopeType.INVALID -> stringResource(R.string.toast_import_failed)
                    }
                    val sizeLabel = remember(fileSizeBytes) { formatVaultFileSize(fileSizeBytes) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(sectionTheme.surfaceElevated)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = envelopeLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = sectionTheme.accentTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (sizeLabel.isNotBlank()) {
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = sectionTheme.secondaryText
                            )
                        }
                    }

                    // Merge vs Replace segmented switch
                    Text(
                        text = stringResource(
                            if (isHinglish) R.string.vault_restore_mode_label_hi else R.string.vault_restore_mode_label
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = sectionTheme.secondaryText
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(sectionTheme.segmentedTrack)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            BackupImportMode.MERGE to stringResource(
                                if (isHinglish) R.string.vault_mode_merge_hi else R.string.vault_mode_merge
                            ),
                            BackupImportMode.REPLACE to stringResource(
                                if (isHinglish) R.string.vault_mode_replace_hi else R.string.vault_mode_replace
                            )
                        ).forEach { (mode, label) ->
                            val selected = mode == importMode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(CircleShape)
                                    .background(if (selected) sectionTheme.accentFill else Color.Transparent)
                                    .then(
                                        if (selected && sectionTheme.accentFillBorder.alpha > 0f) {
                                            Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable(enabled = !isProcessing) { onSelectImportMode(mode) }
                                    .testTag("vault_mode_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (selected) sectionTheme.onAccentFill else sectionTheme.primaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(
                            when {
                                importMode == BackupImportMode.MERGE && isHinglish -> R.string.vault_mode_hint_merge_hi
                                importMode == BackupImportMode.MERGE -> R.string.vault_mode_hint_merge
                                isHinglish -> R.string.vault_mode_hint_replace_hi
                                else -> R.string.vault_mode_hint_replace
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = sectionTheme.secondaryText
                    )

                    val needsPassword = envelopeType == BackupEnvelopeType.ENCRYPTED_PASSWORD
                    if (needsPassword) {
                        VaultPasswordField(
                            value = passwordText,
                            onValueChange = {
                                passwordText = it
                                onPasswordChanged()
                            },
                            showPassword = showPassword,
                            onToggleVisibility = { showPassword = !showPassword },
                            label = stringResource(
                                if (isHinglish) R.string.vault_password_unlock_label_hi else R.string.vault_password_unlock_label
                            ),
                            placeholder = stringResource(
                                if (isHinglish) R.string.vault_password_unlock_hint_hi else R.string.vault_password_unlock_hint
                            ),
                            isError = wrongPassword,
                            enabled = !isProcessing,
                            onDone = {
                                if (passwordText.isNotBlank()) {
                                    onConfirmImport(passwordText.trim())
                                }
                            }
                        )
                        if (wrongPassword) {
                            Text(
                                text = stringResource(
                                    if (isHinglish) R.string.vault_wrong_password_error_hi else R.string.vault_wrong_password_error
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.testTag("vault_wrong_password_text")
                            )
                        }
                    }

                    val canSubmitImport = !isProcessing && (!needsPassword || passwordText.isNotBlank())
                    VaultActionButton(
                        label = stringResource(
                            if (isHinglish) R.string.vault_import_cta_hi else R.string.vault_import_cta
                        ),
                        isLoading = isProcessing,
                        enabled = canSubmitImport,
                        testTag = "vault_confirm_import_button",
                        onClick = { onConfirmImport(passwordText.trim()) }
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    showPassword: Boolean,
    onToggleVisibility: () -> Unit,
    label: String,
    placeholder: String,
    isError: Boolean,
    enabled: Boolean,
    onDone: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        isError = isError,
        label = { Text(label) },
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        trailingIcon = {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = enabled, onClick = onToggleVisibility)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (showPassword) "HIDE" else "SHOW",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = sectionTheme.accentTint
                )
            }
        },
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = sectionTheme.accentTint,
            unfocusedBorderColor = sectionTheme.secondaryText.copy(alpha = 0.35f),
            focusedTextColor = sectionTheme.primaryText,
            unfocusedTextColor = sectionTheme.primaryText,
            focusedLabelColor = sectionTheme.accentTint,
            unfocusedLabelColor = sectionTheme.secondaryText,
            cursorColor = sectionTheme.accentTint
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_password_input")
    )
}

@Composable
private fun VaultActionButton(
    label: String,
    isLoading: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val sectionTheme = LocalSectionTheme.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(
                if (enabled) sectionTheme.accentFill
                else sectionTheme.accentFill.copy(alpha = 0.42f)
            )
            .then(
                if (enabled && sectionTheme.accentFillBorder.alpha > 0f) {
                    Modifier.border(1.dp, sectionTheme.accentFillBorder, CircleShape)
                } else {
                    Modifier
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = sectionTheme.onAccentFill,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = sectionTheme.onAccentFill,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = sectionTheme.onAccentFill,
            maxLines = 1
        )
    }
}

private fun formatVaultFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
}
