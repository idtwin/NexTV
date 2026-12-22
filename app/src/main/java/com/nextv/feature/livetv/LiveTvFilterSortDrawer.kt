package com.nextv.feature.livetv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nextv.ui.components.CinematicFilterSortDrawer
import com.nextv.ui.components.GlassDropdownField
import com.nextv.ui.components.GlassDropdownOption
import com.nextv.ui.components.GlassFilterTagPill
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import java.text.NumberFormat
import java.util.Locale

/**
 * Shared right-side slide-out `FILTER & SORT` drawer for Live TV and TV Guide (EPG).
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveTvFilterSortDrawer(
    isOpen: Boolean,
    currentFilter: LiveTvFilterState,
    profileOptions: List<LiveTvProfileOption>,
    categoriesForProfile: (profileId: String?) -> List<LiveTvCategoryItem>,
    countMatchingChannels: (draft: LiveTvFilterState) -> Int,
    onApply: (LiveTvFilterState) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(currentFilter) }

    LaunchedEffect(isOpen) {
        if (isOpen) {
            draft = currentFilter
        }
    }

    val draftCategories = remember(draft.profileId, isOpen) {
        categoriesForProfile(draft.profileId)
    }
    val draftMatchCount = remember(draft, isOpen) {
        countMatchingChannels(draft)
    }
    val nf = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val applyLabel = "APPLY FILTERS (${nf.format(draftMatchCount)} CHANNELS)"

    CinematicFilterSortDrawer(
        isOpen = isOpen,
        applyButtonLabel = applyLabel,
        onResetAll = {
            draft = LiveTvFilterState()
        },
        onClearAll = {
            draft = LiveTvFilterState()
            onClearAll()
            onDismiss()
        },
        onApply = {
            onApply(draft)
            onDismiss()
        },
        onDismiss = onDismiss,
    ) { firstItemRequester ->
        val profileDropdownOptions = remember(profileOptions) {
            profileOptions.ifEmpty { listOf(LiveTvProfileOption.ALL_ENABLED) }.map { opt ->
                GlassDropdownOption(value = opt.id, label = opt.name)
            }
        }
        val selectedProfileLabel = profileDropdownOptions
            .firstOrNull { it.value == draft.profileId }
            ?.label
            ?: LiveTvProfileOption.ALL_ENABLED.name

        val categoryDropdownOptions = remember(draftCategories) {
            draftCategories.map { cat ->
                GlassDropdownOption(
                    value = cat.id,
                    label = if (cat.id == LiveTvUiState.ALL_CATEGORY_ID) "All Categories" else cat.name,
                    subtitle = "${cat.channelCount} channel(s)",
                )
            }
        }
        val selectedCategoryLabel = categoryDropdownOptions
            .firstOrNull { it.value == draft.categoryId }
            ?.label
            ?: "All Categories"

        val sortDropdownOptions = remember {
            LiveTvSortOption.entries.map { option ->
                GlassDropdownOption(value = option, label = option.label)
            }
        }

        // 1. LIVE TV PROFILE
        GlassDropdownField(
            sectionLabel = "LIVE TV PROFILE",
            selectedLabel = selectedProfileLabel,
            options = profileDropdownOptions,
            selectedValue = draft.profileId,
            triggerFocusRequester = firstItemRequester,
            onSelect = { selectedProfileId ->
                val validCats = categoriesForProfile(selectedProfileId)
                val nextCategoryId = if (validCats.any { it.id == draft.categoryId }) {
                    draft.categoryId
                } else {
                    LiveTvUiState.ALL_CATEGORY_ID
                }
                draft = draft.copy(
                    profileId = selectedProfileId,
                    categoryId = nextCategoryId,
                )
            },
        )

        // 2. CATEGORY / GROUP
        GlassDropdownField(
            sectionLabel = "CATEGORY / GROUP",
            selectedLabel = selectedCategoryLabel,
            options = categoryDropdownOptions,
            selectedValue = draft.categoryId,
            onSelect = { selectedCatId ->
                draft = draft.copy(categoryId = selectedCatId)
            },
        )

        // 3. Quick Toggles: Favorites Only & Has Live EPG
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "QUICK FILTERS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 0.9.sp,
                ),
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.62f),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassFilterTagPill(
                    label = "Favorites Only",
                    isSelected = draft.favoritesOnly,
                    onClick = { draft = draft.copy(favoritesOnly = !draft.favoritesOnly) },
                    modifier = Modifier.focusProperties { left = FocusRequester.Cancel },
                )
                GlassFilterTagPill(
                    label = "Has Live EPG",
                    isSelected = draft.hasLiveEpgOnly,
                    onClick = { draft = draft.copy(hasLiveEpgOnly = !draft.hasLiveEpgOnly) },
                    modifier = Modifier.focusProperties { left = FocusRequester.Cancel },
                )
            }
        }

        // 4. SORT BY
        GlassDropdownField(
            sectionLabel = "SORT BY",
            selectedLabel = draft.sortOption.label,
            options = sortDropdownOptions,
            selectedValue = draft.sortOption,
            onSelect = { option ->
                draft = draft.copy(sortOption = option)
            },
        )
    }
}
