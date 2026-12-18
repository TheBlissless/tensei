package com.blissless.tensei.ui.screens.profile

// Extension functions on MainViewModel (defined in com.blissless.tensei.viewmodel)
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.blissless.tensei.ui.components.SectionHeaderSkeleton
import com.blissless.tensei.ui.components.SkeletonBlock
import com.blissless.tensei.ui.components.TenseiDisclosureHeader
import com.blissless.tensei.ui.components.shimmer
import com.blissless.tensei.ui.theme.Radius
import com.blissless.tensei.ui.theme.Spacing
import com.blissless.tensei.ui.theme.highlightAccentColor

// Skeleton (loading placeholder) layouts for the profile screen.



/**
 * One tab of the profile's bottom tab strip.
 *
 * Rendered as a horizontal pill (icon + label) whose container and content
 * colours cross-fade with selection, matching the segmented controls used in
 * Settings. The old vertical icon-over-label stack made the strip taller than
 * it needed to be and gave selection no shape, only a tinted rectangle.
 */
@Composable
internal fun UserProfileNavButton(
    icon: ImageVector, title: String, isSelected: Boolean,
    onClick: () -> Unit, badge: Int? = null
) {
    val accent = highlightAccentColor()
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) accent.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(200),
        label = "navContainer"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "navContent"
    )

    Row(
        modifier = Modifier
            .clip(Radius.controlShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Icon(
                icon, contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp)
            )
            if (badge != null && badge > 0) {
                androidx.compose.material3.Badge(
                    modifier = Modifier.offset(x = 10.dp, y = (-4).dp),
                    containerColor = accent
                ) {
                    Text(badge.toString(), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(modifier = Modifier.width(Spacing.xs))
        Text(
            title,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}


/**
 * Mirrors the geometry of [TenseiDisclosureHeader] so switching tabs doesn't
 * reflow once the real headers land.
 */
@Composable
private fun ProfileHeaderSkeleton(modifier: Modifier = Modifier) {
    SectionHeaderSkeleton(
        modifier = modifier.padding(horizontal = Spacing.xs, vertical = Spacing.sm)
    )
}


@Composable
internal fun ProfileAboutSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .shimmer()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp),
            cornerRadius = 14.dp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBlock(
                modifier = Modifier.size(64.dp),
                cornerRadius = 32.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(140.dp)
                        .height(16.dp)
                )
                SkeletonBlock(
                    modifier = Modifier
                        .width(90.dp)
                        .height(11.dp)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            repeat(3) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(56.dp)
                            .height(12.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(34.dp)
                            .height(20.dp)
                    )
                }
            }
        }
        ProfileHeaderSkeleton()
        repeat(3) {
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                cornerRadius = 12.dp,
            )
        }
        ProfileHeaderSkeleton()
        repeat(3) {
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
                cornerRadius = 12.dp,
            )
        }
    }
}


@Composable
internal fun ProfileFavoritesSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .shimmer()
            // Mirrors the favourites grid's inset so the headers don't shift.
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProfileHeaderSkeleton()
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f),
                            cornerRadius = 12.dp,
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(0.85f)
                                .height(12.dp)
                        )
                        SkeletonBlock(
                            modifier = Modifier
                                .fillMaxWidth(0.5f)
                                .height(9.dp)
                        )
                    }
                }
            }
        }
        ProfileHeaderSkeleton()
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) {
                SkeletonBlock(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(2f / 3f),
                    cornerRadius = 12.dp,
                )
            }
        }
    }
}


@Composable
internal fun ProfileHistorySkeleton() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .shimmer()
            // Mirrors the history list's inset so the headers don't shift.
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ProfileHeaderSkeleton()
        repeat(5) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(56.dp)
                        .height(80.dp),
                    cornerRadius = 10.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(12.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(84.dp)
                            .height(16.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(56.dp)
                            .height(9.dp)
                    )
                }
            }
        }
        ProfileHeaderSkeleton()
        repeat(2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(56.dp)
                        .height(80.dp),
                    cornerRadius = 10.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.6f)
                            .height(12.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .width(72.dp)
                            .height(16.dp)
                    )
                }
            }
        }
    }
}
