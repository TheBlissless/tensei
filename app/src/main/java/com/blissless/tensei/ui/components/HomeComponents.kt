package com.blissless.tensei.ui.components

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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.SectionAccentWidth
import com.blissless.tensei.ui.theme.SectionStripeShape
import com.blissless.tensei.ui.theme.Sizes
import com.blissless.tensei.ui.theme.Spacing


@Composable
fun LoadingSkeleton(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .shimmer(),
        verticalArrangement = Arrangement.spacedBy(Spacing.section),
    ) {
        repeat(3) { sectionIndex ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.gutter)
            ) {
                Box(
                    modifier = Modifier
                        .width(SectionAccentWidth)
                        .height(20.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, SectionStripeShape)
                )
                Spacer(modifier = Modifier.width(Spacing.md))
                SkeletonBlock(modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(Spacing.sm))
                SkeletonBlock(modifier = Modifier.width(140.dp).height(14.dp))
                Spacer(modifier = Modifier.weight(1f))
                SkeletonBlock(
                    modifier = Modifier
                        .width(32.dp)
                        .height(18.dp),
                    cornerRadius = Radius.chip
                )
            }

            TenseiRailSkeleton(itemCount = 4)
        }
    }
}


/**
 * Home's section header.
 *
 * Now a thin wrapper over [TenseiSectionHeader] so the Home rails and the
 * Explore rails render the same label instead of looking like two features.
 */
@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    count: Int,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit = {}
) {
    TenseiSectionHeader(
        title = title,
        icon = icon,
        count = count,
        accent = iconTint,
        onClick = if (count > 0) onClick else null,
    )
}


/**
 * Status pill used by the list-status dialogs.
 *
 * Previously the unselected state was hardcoded to `Color.White.copy(0.08f)`,
 * which meant these pills were invisible in light mode. Both states now derive
 * from the colour scheme.
 */
@Composable
fun StatusButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = MaterialTheme.colorScheme.primary
) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        modifier = modifier.height(Sizes.controlHeight),
        shape = Radius.controlShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) selectedColor else scheme.surfaceVariant,
            contentColor = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(Spacing.xs))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
