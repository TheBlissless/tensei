package com.blissless.tensei.ui.screens.search

import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.blissless.tensei.R
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import java.util.Calendar

// Bottom sheets for the advanced-search filters (single/multi select,
// year range).



// ─────────────────────────────────────────────────────────────────────────
// Filter sheets
// ─────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SingleSelectFilterSheet(
    title: String,
    options: List<Pair<String, String>>,
    selectedValue: String?,
    anyLabel: String,
    isOled: Boolean,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xxl)) {
            SheetTitle(title)
            SheetOptionRow(
                label = anyLabel,
                selected = selectedValue == null,
                onClick = { onSelect(null); onDismiss() },
            )
            options.forEach { (value, label) ->
                SheetOptionRow(
                    label = label,
                    selected = selectedValue == value,
                    onClick = { onSelect(value); onDismiss() },
                )
            }
        }
    }
}


/**
 * Sort sheet with an explicit ascending / descending toggle.
 *
 * The old sheet listed every sort twice (the "Any" row was labelled
 * "Popularity" and the list also had a Popularity entry) and had no way to
 * reverse the order. This sheet lists each field exactly once and pairs it with
 * a persistent direction toggle at the top.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SortFilterSheet(
    selectedSort: String,
    selectedDirection: SortDirection,
    isOled: Boolean,
    onSelectSort: (String) -> Unit,
    onSelectDirection: (SortDirection) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xxl)) {
            SheetTitle(title = stringResource(R.string.search_sort))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                SortDirectionChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.search_sort_descending),
                    icon = Icons.Default.ArrowDownward,
                    selected = selectedDirection == SortDirection.DESC,
                    isOled = isOled,
                    onClick = { onSelectDirection(SortDirection.DESC) },
                )
                SortDirectionChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.search_sort_ascending),
                    icon = Icons.Default.ArrowUpward,
                    selected = selectedDirection == SortDirection.ASC,
                    isOled = isOled,
                    onClick = { onSelectDirection(SortDirection.ASC) },
                )
            }
            Spacer(Modifier.height(Spacing.md))
            ALL_SORT_OPTIONS.forEach { option ->
                SheetOptionRow(
                    label = stringResource(option.labelRes),
                    selected = selectedSort == option.key,
                    onClick = { onSelectSort(option.key) },
                )
            }
        }
    }
}


@Composable
private fun SortDirectionChip(
    modifier: Modifier = Modifier,
    label: String,
    icon: ImageVector,
    selected: Boolean,
    isOled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.16f) else searchContainerColor(isOled, raised = true),
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(vertical = Spacing.sm),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(Spacing.xs))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.xl, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MultiSelectFilterSheet(
    title: String,
    hint: String,
    options: List<String>,
    selected: Set<String>,
    isOled: Boolean,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    isLoading: Boolean = false,
    emptyMessage: String? = null,
    onRetry: (() -> Unit)? = null,
) {
    var searchQuery by remember { mutableStateOf("") }
    val filtered = remember(options, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) options else options.filter { it.contains(q, ignoreCase = true) }
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xxl)) {
            SheetTitle(
                title = title,
                subtitle = if (selected.isNotEmpty()) {
                    stringResource(R.string.search_tags_selected_count, selected.size)
                } else null,
            )
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .height(40.dp),
                shape = Radius.chipShape,
                color = searchContainerColor(isOled, raised = true),
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = hint,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                innerTextField()
                            }
                        },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.xxl),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
                    }
                }

                filtered.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(Spacing.xxl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = emptyMessage ?: stringResource(R.string.search_no_matches),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (onRetry != null) {
                            Spacer(Modifier.height(Spacing.sm))
                            TextButton(onClick = onRetry) {
                                Text(stringResource(R.string.search_retry))
                            }
                        }
                    }
                }

                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = Spacing.xl),
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            filtered.forEach { option ->
                                SelectableChip(
                                    label = option,
                                    selected = option in selected,
                                    isOled = isOled,
                                    onClick = { onToggle(option) },
                                )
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
internal fun YearFilterSheet(
    current: String,
    isOled: Boolean,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    val thisYear = remember { Calendar.getInstance().get(Calendar.YEAR) }
    val years = remember(thisYear) { (thisYear downTo thisYear - 25).toList() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = searchSheetColor(isOled),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.xxl)) {
            SheetTitle(title = stringResource(R.string.search_year))
            BasicTextField(
                value = text,
                onValueChange = { if (it.all { c -> c.isDigit() } && it.length <= 4) text = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
                    .height(44.dp)
                    .clip(Radius.chipShape)
                    .background(searchContainerColor(isOled, raised = true))
                    .padding(horizontal = Spacing.md),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_year_hint),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            Spacer(Modifier.height(Spacing.lg))
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                years.forEach { year ->
                    SelectableChip(
                        label = year.toString(),
                        selected = text == year.toString(),
                        isOled = isOled,
                        onClick = { text = year.toString() },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextButton(
                    onClick = { onSelect(""); onDismiss() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.search_any))
                }
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = Radius.controlShape,
                    color = MaterialTheme.colorScheme.primary,
                    onClick = { onSelect(text); onDismiss() },
                ) {
                    Box(modifier = Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.search_action),
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}


@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    isOled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.16f) else searchContainerColor(isOled, raised = true),
        border = BorderStroke(
            1.dp,
            if (selected) accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}


@Composable
private fun SheetTitle(
    title: String,
    subtitle: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.xl, vertical = Spacing.md)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(Spacing.xxs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
