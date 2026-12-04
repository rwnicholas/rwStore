package com.rwstore.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.rwstore.app.data.model.AppInstallState
import com.rwstore.app.data.model.DownloadState
import com.rwstore.app.data.model.GitHubAsset
import com.rwstore.app.data.model.StoreAppUiModel
import com.rwstore.app.ui.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StoreAppCard(
    item: StoreAppUiModel,
    showVersionDiff: Boolean,
    onCardClick: () -> Unit,
    onInstallOrUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenApp: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val app = item.app
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onCardClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppAvatar(
                    packageName = item.installedInfo?.packageName,
                    name = app.name
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (app.isPrivate) {
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Private repository",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (app.isPrerelease) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "PRE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(2.dp))

                    val subtitle = buildString {
                        if (showVersionDiff && item.installedVersionDisplay != null) {
                            append("${item.installedVersionDisplay} → ${app.latestTag}")
                        } else {
                            append(app.latestTag)
                        }
                        append("  •  ")
                        append(FormatUtils.formatBytes(app.recommendedAsset.size))
                        val relDate = FormatUtils.formatRelativeIsoDate(app.publishedAt)
                        if (relDate.isNotEmpty()) {
                            append("  •  ")
                            append(relDate)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.installState == AppInstallState.UPDATE_AVAILABLE) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(Modifier.width(8.dp))

                ActionButton(
                    item = item,
                    onInstallOrUpdate = onInstallOrUpdate,
                    onCancelDownload = onCancelDownload,
                    onOpenApp = onOpenApp
                )
            }

            if (app.description.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else if (showVersionDiff && app.releaseNotes.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = app.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            when (val dl = item.downloadState) {
                is DownloadState.Downloading -> {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { dl.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Downloading ${FormatUtils.formatBytes(dl.bytesRead)} / ${FormatUtils.formatBytes(dl.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                is DownloadState.Installing -> {
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Opening Android installer…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                is DownloadState.Error -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = dl.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                DownloadState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun AppAvatar(packageName: String?, name: String) {
    val context = LocalContext.current
    val packageIcon by produceState<ImageBitmap?>(initialValue = null, key1 = packageName) {
        value = if (packageName.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.packageManager
                        .getApplicationIcon(packageName)
                        .toBitmap(width = 128, height = 128)
                        .asImageBitmap()
                }.getOrNull()
            }
        }
    }

    val icon = packageIcon
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
        )
    } else {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            val initials = remember(name) { buildAppInitials(name) }
            if (initials.isNotEmpty()) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = name,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

private fun buildAppInitials(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    val words = trimmed.split(Regex("[-_\\s]+")).filter { it.isNotEmpty() }
    if (words.size >= 2) {
        return "${words[0].first().uppercaseChar()}${words[1].first().uppercaseChar()}"
    }
    val upperChars = trimmed.filter { it.isUpperCase() }
    if (upperChars.length >= 2) {
        return upperChars.take(2)
    }
    return trimmed.take(2).uppercase()
}

@Composable
private fun ActionButton(
    item: StoreAppUiModel,
    onInstallOrUpdate: () -> Unit,
    onCancelDownload: () -> Unit,
    onOpenApp: (String) -> Unit
) {
    when (item.downloadState) {
        is DownloadState.Downloading -> {
            IconButton(onClick = onCancelDownload) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Cancel download"
                )
            }
        }
        is DownloadState.Installing -> {
            FilledTonalButton(onClick = {}, enabled = false) {
                Text("Installing")
            }
        }
        else -> {
            when (item.installState) {
                AppInstallState.NOT_INSTALLED -> {
                    FilledTonalButton(onClick = onInstallOrUpdate) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Install")
                    }
                }
                AppInstallState.UPDATE_AVAILABLE -> {
                    Button(onClick = onInstallOrUpdate) {
                        Icon(
                            imageVector = Icons.Default.SystemUpdate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Update")
                    }
                }
                AppInstallState.INSTALLED -> {
                    val pkg = item.installedInfo?.packageName
                    if (pkg != null) {
                        OutlinedButton(onClick = { onOpenApp(pkg) }) {
                            Text("Open")
                        }
                    } else {
                        FilledTonalButton(onClick = onInstallOrUpdate) {
                            Text("Install")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailsSheet(
    item: StoreAppUiModel,
    onDismiss: () -> Unit,
    onInstallOrUpdate: (GitHubAsset) -> Unit,
    onOpenApp: (String) -> Unit,
    onUninstallApp: (String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val app = item.app
    var selectedAssetId by remember(app.repoFullName, app.latestTag) {
        mutableLongStateOf(app.recommendedAsset.id)
    }
    val selectedAsset = app.apkAssets.firstOrNull { it.id == selectedAssetId } ?: app.recommendedAsset

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppAvatar(packageName = item.installedInfo?.packageName, name = app.name)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = app.repoFullName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        val url = app.releaseUrl.ifBlank { app.htmlUrl }
                        if (url.isNotBlank()) {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = "Open on GitHub"
                    )
                }
            }

            if (app.description.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = app.description,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {},
                    label = { Text("Latest: ${app.latestTag}") }
                )
                item.installedVersionDisplay?.let { installed ->
                    AssistChip(
                        onClick = {},
                        label = { Text("Installed: $installed") }
                    )
                }
            }

            item.installedInfo?.packageName?.let { pkg ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Package: $pkg",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(16.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val isBusy = item.downloadState is DownloadState.Downloading ||
                    item.downloadState is DownloadState.Installing

                Button(
                    onClick = { onInstallOrUpdate(selectedAsset) },
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    val label = when (item.installState) {
                        AppInstallState.UPDATE_AVAILABLE -> "Update (${FormatUtils.formatBytes(selectedAsset.size)})"
                        AppInstallState.INSTALLED -> "Reinstall (${FormatUtils.formatBytes(selectedAsset.size)})"
                        AppInstallState.NOT_INSTALLED -> "Install (${FormatUtils.formatBytes(selectedAsset.size)})"
                    }
                    Text(label)
                }

                item.installedInfo?.packageName?.let { pkg ->
                    FilledTonalButton(onClick = { onOpenApp(pkg) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Open", modifier = Modifier.size(18.dp))
                    }
                    OutlinedButton(
                        onClick = { onUninstallApp(pkg) },
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        )
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Uninstall", modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (app.apkAssets.size > 1) {
                Spacer(Modifier.height(20.dp))
                HorizontalDivider()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "APK Assets (${app.apkAssets.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                app.apkAssets.forEach { asset ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedAssetId = asset.id }
                            .padding(vertical = 6.dp)
                    ) {
                        RadioButton(
                            selected = asset.id == selectedAsset.id,
                            onClick = { selectedAssetId = asset.id }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = asset.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(FormatUtils.formatBytes(asset.size))
                                    if (asset.id == app.recommendedAssetId) {
                                        append("  •  Recommended for this device")
                                    }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            Text(
                text = "Release Notes (${app.releaseName})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = app.releaseNotes.ifBlank { "No release notes provided." },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
