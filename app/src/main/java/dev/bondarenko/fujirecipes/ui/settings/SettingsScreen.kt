package dev.bondarenko.fujirecipes.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.bondarenko.fujirecipes.BuildConfig
import dev.bondarenko.fujirecipes.FujiRecipesApp
import dev.bondarenko.fujirecipes.R
import dev.bondarenko.fujirecipes.core.settings.NavDestinationId
import dev.bondarenko.fujirecipes.core.settings.RecipeViewMode
import dev.bondarenko.fujirecipes.core.settings.StoredUiPreferences
import dev.bondarenko.fujirecipes.ui.common.SectionHeader
import dev.bondarenko.fujirecipes.ui.lab.rememberRawLabFolderChooser
import dev.bondarenko.fujirecipes.ui.shell.icon
import dev.bondarenko.fujirecipes.ui.shell.moreSubtitleRes
import dev.bondarenko.fujirecipes.ui.shell.moreTitleRes
import dev.bondarenko.fujirecipes.ui.theme.FujiTheme
import dev.bondarenko.fujirecipes.ui.theme.icons.ArrowBack
import dev.bondarenko.fujirecipes.ui.theme.icons.FujiIcons
import dev.bondarenko.fujirecipes.ui.theme.icons.Info
import dev.bondarenko.fujirecipes.ui.theme.icons.KeyboardArrowRight

/**
 * More — everything the app can do to the library that is not a preference or pinned to the bottom bar.
 *
 * Preferences live on [SettingsScreen], behind the button each page carries.
 */
@Composable
fun MoreScreen(
    onOpenCleanup: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenFileImport: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenAbout: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onOpenRawEditor: () -> Unit = {},
    pinnedDestinations: Set<NavDestinationId> = NavDestinationId.DEFAULT_PINNED.toSet(),
    onOpenDestination: ((NavDestinationId) -> Unit)? = null,
) {
    val openDest: (NavDestinationId) -> Unit = { dest ->
        if (onOpenDestination != null) {
            onOpenDestination(dest)
        } else {
            when (dest) {
                NavDestinationId.RAW_EDITOR -> onOpenRawEditor()
                NavDestinationId.CLEANUP -> onOpenCleanup()
                NavDestinationId.IMPORT_CAMERA -> onOpenImport()
                NavDestinationId.IMPORT_FILE -> onOpenFileImport()
                NavDestinationId.EXPORT -> onOpenExport()
                else -> {}
            }
        }
    }

    val featureItems = listOf(
        NavDestinationId.LIBRARY,
        NavDestinationId.ANALYZE,
        NavDestinationId.LAB,
        NavDestinationId.PHOTOS,
        NavDestinationId.RAW_EDITOR,
    ).filterNot { it in pinnedDestinations }

    val maintenanceItems = listOf(
        NavDestinationId.CLEANUP,
    ).filterNot { it in pinnedDestinations }

    val backupItems = listOf(
        NavDestinationId.IMPORT_CAMERA,
        NavDestinationId.IMPORT_FILE,
        NavDestinationId.EXPORT,
    ).filterNot { it in pinnedDestinations }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(contentPadding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stringResource(R.string.nav_more),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        featureItems.forEach { dest ->
            SettingsCard(
                title = stringResource(dest.moreTitleRes),
                subtitle = stringResource(dest.moreSubtitleRes),
                icon = dest.icon,
                onClick = { openDest(dest) },
                showChevron = true,
            )
        }

        if (maintenanceItems.isNotEmpty()) {
            SectionHeader(stringResource(R.string.settings_maintenance))

            maintenanceItems.forEach { dest ->
                SettingsCard(
                    title = stringResource(dest.moreTitleRes),
                    subtitle = stringResource(dest.moreSubtitleRes),
                    icon = dest.icon,
                    onClick = { openDest(dest) },
                    showChevron = true,
                )
            }
        }

        if (backupItems.isNotEmpty()) {
            if (featureItems.isNotEmpty() || maintenanceItems.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }

            SectionHeader(stringResource(R.string.settings_backup_restore))

            backupItems.forEach { dest ->
                SettingsCard(
                    title = stringResource(dest.moreTitleRes),
                    subtitle = stringResource(dest.moreSubtitleRes),
                    icon = dest.icon,
                    onClick = { openDest(dest) },
                    showChevron = true,
                )
            }
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )

        SectionHeader(stringResource(R.string.settings_about))

        SettingsCard(
            title = stringResource(R.string.about_title),
            subtitle = stringResource(R.string.settings_about_subtitle),
            icon = FujiIcons.Info,
            onClick = onOpenAbout,
            showChevron = true,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecipeViewModeSetting(
    mode: RecipeViewMode,
    onSelectMode: (RecipeViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.settings_view_mode_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.settings_view_mode_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            ToggleButton(
                checked = mode == RecipeViewMode.GRID,
                onCheckedChange = { onSelectMode(RecipeViewMode.GRID) },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_view_mode_grid))
            }
            ToggleButton(
                checked = mode == RecipeViewMode.LIST,
                onCheckedChange = { onSelectMode(RecipeViewMode.LIST) },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.settings_view_mode_list))
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: (() -> Unit)?,
    showChevron: Boolean = false,
    danger: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val containerColor = if (danger) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    val borderColor = if (danger) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    val cardColors = CardDefaults.cardColors(containerColor = containerColor)
    val cardBorder = BorderStroke(1.dp, borderColor)
    val cardModifier = modifier.fillMaxWidth()
    val cardContent: @Composable ColumnScope.() -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (danger) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(24.dp),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (danger) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (danger) {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }

            if (showChevron) {
                Icon(
                    imageVector = FujiIcons.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = cardModifier,
            shape = shape,
            colors = cardColors,
            border = cardBorder,
            content = cardContent,
        )
    } else {
        Card(
            modifier = cardModifier,
            shape = shape,
            colors = cardColors,
            border = cardBorder,
            content = cardContent,
        )
    }
}

@Composable
fun MoreRouteContent(
    onOpenCleanup: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenFileImport: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenAbout: () -> Unit,
    contentPadding: PaddingValues,
    onOpenRawEditor: () -> Unit,
    pinnedDestinations: Set<NavDestinationId> = NavDestinationId.DEFAULT_PINNED.toSet(),
    onOpenDestination: ((NavDestinationId) -> Unit)? = null,
) {
    MoreScreen(
        onOpenRawEditor = onOpenRawEditor,
        onOpenCleanup = onOpenCleanup,
        onOpenImport = onOpenImport,
        onOpenFileImport = onOpenFileImport,
        onOpenExport = onOpenExport,
        onOpenAbout = onOpenAbout,
        contentPadding = contentPadding,
        pinnedDestinations = pinnedDestinations,
        onOpenDestination = onOpenDestination,
    )
}

/**
 * Settings — the preferences that change how the library reads.
 *
 * Its own page, reached by the button every other page carries, with a top bar and a back
 * arrow like the other subpages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    preferences: StoredUiPreferences,
    onSelectRecipeViewMode: (RecipeViewMode) -> Unit,
    onToggleShowPhotos: (Boolean) -> Unit,
    onToggleShowTags: (Boolean) -> Unit,
    onToggleShowFilmSimulation: (Boolean) -> Unit,
    onToggleShowRating: (Boolean) -> Unit,
    onBack: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onChooseRawLabFolder: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.titleLarge,
                )
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = FujiIcons.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = contentPadding.calculateBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionHeader(stringResource(R.string.settings_section_recipe_view))

            RecipeViewModeSetting(
                mode = preferences.recipeViewMode,
                onSelectMode = onSelectRecipeViewMode,
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            SectionHeader(stringResource(R.string.settings_section_library))

            SettingsToggleRow(
                title = stringResource(R.string.settings_photos_title),
                checked = preferences.showPhotos,
                onCheckedChange = onToggleShowPhotos,
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_tags_title),
                checked = preferences.showTags,
                onCheckedChange = onToggleShowTags,
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_film_simulation_title),
                checked = preferences.showFilmSimulation,
                onCheckedChange = onToggleShowFilmSimulation,
            )

            SettingsToggleRow(
                title = stringResource(R.string.settings_rating_title),
                checked = preferences.showRating,
                onCheckedChange = onToggleShowRating,
            )

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            SectionHeader(stringResource(R.string.lab_title))

            SettingsCard(
                title = stringResource(R.string.lab_start_folder_title),
                subtitle = stringResource(R.string.settings_lab_start_folder_subtitle),
                icon = NavDestinationId.LAB.icon,
                onClick = onChooseRawLabFolder,
                showChevron = true,
            )
        }
    }
}

@Composable
fun SettingsRouteContent(onBack: () -> Unit, contentPadding: PaddingValues) {
    val container = (LocalContext.current.applicationContext as FujiRecipesApp).container
    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))
    val preferences by viewModel.state.collectAsStateWithLifecycle()
    val folder by container.uiPreferences.rawLabStartFolder.collectAsStateWithLifecycle(initialValue = null)
    val chooseFolder = rememberRawLabFolderChooser(container.uiPreferences)

    SettingsScreen(
        preferences = preferences,
        onSelectRecipeViewMode = viewModel::onSelectRecipeViewMode,
        onToggleShowPhotos = viewModel::onToggleShowPhotos,
        onToggleShowTags = viewModel::onToggleShowTags,
        onToggleShowFilmSimulation = viewModel::onToggleShowFilmSimulation,
        onToggleShowRating = viewModel::onToggleShowRating,
        onBack = onBack,
        contentPadding = contentPadding,
        onChooseRawLabFolder = { chooseFolder(folder?.takeIf(String::isNotEmpty)?.toUri()) },
    )
}

@Preview(name = "More — light", showBackground = true, heightDp = 900)
@Preview(name = "More — dark", showBackground = true, uiMode = 0x20, heightDp = 900)
@Composable
private fun MorePreview() {
    FujiTheme {
        MoreScreen(
            onOpenCleanup = {},
            onOpenImport = {},
            onOpenFileImport = {},
            onOpenExport = {},
            onOpenAbout = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Settings — light", showBackground = true, heightDp = 900)
@Preview(name = "Settings — dark", showBackground = true, uiMode = 0x20, heightDp = 900)
@Composable
private fun SettingsPreview() {
    FujiTheme {
        SettingsScreen(
            preferences = StoredUiPreferences(),
            onSelectRecipeViewMode = {},
            onToggleShowPhotos = {},
            onToggleShowTags = {},
            onToggleShowFilmSimulation = {},
            onToggleShowRating = {},
            onBack = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
