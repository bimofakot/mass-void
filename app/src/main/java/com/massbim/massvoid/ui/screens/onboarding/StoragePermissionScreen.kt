package com.massbim.massvoid.ui.screens.onboarding

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.massbim.massvoid.R
import com.massbim.massvoid.core.util.StorageStatsProvider
import com.massbim.massvoid.ui.components.rememberStoragePermissionLauncher

@Composable
fun StoragePermissionScreen(
    onPermissionCompleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val launcher = rememberStoragePermissionLauncher {
        onPermissionCompleted()
    }

    LaunchedEffect(Unit) {
        if (StorageStatsProvider.hasFullStoragePermission(context)) {
            onPermissionCompleted()
        }
    }

    LifecycleResumeEffect(Unit) {
        if (StorageStatsProvider.hasFullStoragePermission(context)) {
            onPermissionCompleted()
        }
        onPauseOrDispose { }
    }

    OnboardingScreenLayout(
        modifier = modifier,
        footerHorizontalAlignment = Alignment.Start,
        footerSpacing = 10.dp,
        footer = {
            Button(
                onClick = { launcher.launch() },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("permission_grant_button"),
            ) {
                Text(
                    text = stringResource(R.string.perm_cta_grant),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            OutlinedButton(
                onClick = onPermissionCompleted,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .testTag("permission_skip_button"),
            ) {
                Text(
                    text = stringResource(R.string.perm_cta_skip),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OnboardingIconBox(
                icon = Icons.Outlined.FolderOpen,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                iconTint = MaterialTheme.colorScheme.onPrimaryContainer,
                containerSize = 44.dp,
                iconSize = 22.dp,
            )
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = MaterialTheme.shapes.small,
            ) {
                Text(
                    text = stringResource(R.string.perm_badge),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        OnboardingTitleBlock(
            title = stringResource(R.string.perm_title),
            subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                stringResource(R.string.perm_subtitle_api30)
            } else {
                stringResource(R.string.perm_subtitle_legacy)
            },
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PermissionBulletRow(stringResource(R.string.perm_point_1))
                PermissionBulletRow(stringResource(R.string.perm_point_2))
            }
        }
    }
}

@Composable
private fun PermissionBulletRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Outlined.CheckCircleOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(18.dp),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
