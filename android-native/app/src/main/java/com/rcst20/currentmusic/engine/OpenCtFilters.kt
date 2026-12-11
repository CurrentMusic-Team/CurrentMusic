package com.rcst20.currentmusic.engine

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun CtFilterPill(
    label: String,
    selected: Boolean = false,
    expand: Boolean = false,
    leadingIcon: Int? = null,
    trailingIcon: Int? = null,
    trailingDescription: String? = null,
    onTrailingClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 38.dp).widthIn(max = 260.dp),
        shape = CircleShape,
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    ) {
        Row(
            Modifier.padding(start = 14.dp, end = if (trailingIcon != null) 8.dp else 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(painterResource(leadingIcon), null, Modifier.size(15.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (expand) Icon(painterResource(R.drawable.ic_triangle_down), null, Modifier.size(10.dp))
            if (trailingIcon != null && onTrailingClick != null) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onTrailingClick),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(trailingIcon), trailingDescription, Modifier.size(13.dp))
                }
            }
        }
    }
}

@Composable
internal fun CtTabs(labels: List<String>, selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CtDimens.Page, vertical = 8.dp),
        shape = CircleShape,
        color = colors.surfaceContainerLow
    ) {
        Row(Modifier.selectableGroup().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEach { label ->
                val active = label == selected
                Surface(
                    Modifier.weight(1f).selectable(active, role = Role.Tab, onClick = { onSelect(label) }),
                    shape = CircleShape,
                    color = if (active) colors.primary else Color.Transparent,
                    contentColor = if (active) colors.onPrimary else colors.onSurfaceVariant
                ) {
                    Box(Modifier.heightIn(min = 38.dp).padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun CtRadioOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainer
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant
                    )
                }
            }
            RadioButton(selected, onClick = null)
        }
    }
}

@Composable
internal fun CtChoiceMenu(title: String, options: Map<String, String>, value: String, change: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    CtFilterPill(options[value] ?: title, selected = value.isNotBlank(), expand = true) { expanded = true }
    if (expanded) GlassSheet(onDismissRequest = { expanded = false }) {
        LazyColumn(
            Modifier.fillMaxWidth().heightIn(max = 520.dp),
            contentPadding = PaddingValues(CtDimens.Page),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            items(options.entries.toList(), key = { it.key }) { option ->
                CtRadioOptionRow(option.value, selected = option.key == value, onClick = {
                    change(option.key); expanded = false
                })
            }
        }
    }
}

@Composable
internal fun CtFilterRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = CtDimens.Page, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = content
    )
}
