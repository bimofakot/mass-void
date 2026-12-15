package com.massvoid.massbim.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.massvoid.massbim.R
import com.massvoid.massbim.core.util.LauncherIconStyle
import com.massvoid.massbim.data.preferences.UserPreferencesState
import com.massvoid.massbim.ui.StorageDashboardUiState
import com.massvoid.massbim.ui.screens.explore.ExploreScreen
import com.massvoid.massbim.ui.screens.home.HomeScreen
import com.massvoid.massbim.ui.screens.settings.SettingsScreen
import com.massvoid.massbim.ui.screens.trash.TrashScreen
import com.massvoid.massbim.ui.theme.ThemeMode
import kotlinx.serialization.Serializable

@Serializable
sealed interface MassVoidTabKey : NavKey

@Serializable
data object HomeKey : MassVoidTabKey

@Serializable
data object ExploreKey : MassVoidTabKey

@Serializable
data object TrashKey : MassVoidTabKey

@Serializable
data object SettingsKey : MassVoidTabKey

enum class MassVoidDestination(
    val key: MassVoidTabKey,
    @param:StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        key = HomeKey,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_tab_home",
    ),
    EXPLORE(
        key = ExploreKey,
        labelRes = R.string.nav_explore,
        selectedIcon = Icons.Filled.Explore,
        unselectedIcon = Icons.Outlined.Explore,
        testTag = "nav_tab_explore",
    ),
    TRASH(
        key = TrashKey,
        labelRes = R.string.nav_trash,
        selectedIcon = Icons.Filled.Delete,
        unselectedIcon = Icons.Outlined.DeleteOutline,
        testTag = "nav_tab_trash",
    ),
    SETTINGS(
        key = SettingsKey,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings",
    ),
}

@Composable
fun MassVoidMainShell(
    preferences: UserPreferencesState,
    storageDashboardState: StorageDashboardUiState,
    isRefreshing: Boolean,
    onRefreshStorage: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onSelectLauncherIcon: (LauncherIconStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(HomeKey)
    val currentKey = backStack.lastOrNull() ?: HomeKey

    val itemColors = NavigationSuiteDefaults.itemColors(
        navigationBarItemColors = NavigationBarItemDefaults.colors(
            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedTextColor = MaterialTheme.colorScheme.onSurface,
        ),
    )

    NavigationSuiteScaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        navigationSuiteItems = {
            MassVoidDestination.entries.forEach { destination ->
                val isSelected = currentKey == destination.key
                item(
                    selected = isSelected,
                    onClick = {
                        if (!isSelected) {
                            while (backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                            if (destination.key != HomeKey) {
                                backStack.add(destination.key)
                            }
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = if (isSelected) destination.selectedIcon else destination.unselectedIcon,
                            contentDescription = stringResource(destination.labelRes),
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(destination.labelRes),
                            maxLines = 1,
                        )
                    },
                    colors = itemColors,
                    modifier = Modifier.testTag(destination.testTag),
                )
            }
        },
    ) {
        NavDisplay(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                    ),
                ),
            backStack = backStack,
            onBack = {
                if (backStack.size > 1) {
                    backStack.removeLastOrNull()
                }
            },
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = { key ->
                when (key) {
                    is HomeKey -> NavEntry(key) {
                        HomeScreen(
                            uiState = storageDashboardState,
                            isRefreshing = isRefreshing,
                            onRefresh = onRefreshStorage,
                        )
                    }

                    is ExploreKey -> NavEntry(key) {
                        ExploreScreen()
                    }

                    is TrashKey -> NavEntry(key) {
                        TrashScreen()
                    }

                    is SettingsKey -> NavEntry(key) {
                        SettingsScreen(
                            preferences = preferences,
                            onSelectThemeMode = onSelectThemeMode,
                            onToggleDynamicColor = onToggleDynamicColor,
                            onSelectLauncherIcon = onSelectLauncherIcon,
                        )
                    }

                    else -> NavEntry(key) {
                        HomeScreen(
                            uiState = storageDashboardState,
                            isRefreshing = isRefreshing,
                            onRefresh = onRefreshStorage,
                        )
                    }
                }
            },
        )
    }
}
