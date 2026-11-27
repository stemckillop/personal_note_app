package com.squishy.mynotesapp.ui.notes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.squishy.mynotesapp.data.local.NoteGroupEntity
import com.squishy.mynotesapp.data.settings.NoteLayout

/**
 * The tab bar across the top: one tab per group, then a menu with "Add tab", list/grid and
 * "Hide actioned notes".
 * Long-press a tab to rename, lock or delete it. Secure tabs show a padlock.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun GroupTabs(
    groups: List<NoteGroupEntity>,
    selectedIndex: Int,
    isUnlocked: (NoteGroupEntity) -> Boolean,
    layout: NoteLayout,
    hideActioned: Boolean,
    onSelect: (NoteGroupEntity) -> Unit,
    onLongPress: (NoteGroupEntity) -> Unit,
    onToggleLayout: () -> Unit,
    onAddGroup: () -> Unit,
    onHideActionedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp, modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.statusBarsPadding()) {
            if (groups.isNotEmpty()) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = selectedIndex.coerceIn(0, groups.lastIndex),
                    edgePadding = 8.dp,
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.weight(1f),
                ) {
                    groups.forEachIndexed { index, group ->
                        val selected = index == selectedIndex
                        val color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp, minWidth = 72.dp)
                                .combinedClickable(
                                    onClick = { onSelect(group) },
                                    onLongClick = { onLongPress(group) },
                                    onLongClickLabel = "Edit tab",
                                )
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (group.isSecure) {
                                    val unlocked = isUnlocked(group)
                                    Icon(
                                        imageVector = if (unlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                        contentDescription = if (unlocked) "Unlocked" else "Locked",
                                        tint = color,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = group.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = color,
                                )
                            }
                        }
                    }
                }
            } else {
                Box(Modifier.weight(1f))
            }
            TabBarMenu(
                layout = layout,
                hideActioned = hideActioned,
                onAddGroup = onAddGroup,
                onToggleLayout = onToggleLayout,
                onHideActionedChange = onHideActionedChange,
            )
        }
    }
}

@Composable
private fun TabBarMenu(
    layout: NoteLayout,
    hideActioned: Boolean,
    onAddGroup: () -> Unit,
    onToggleLayout: () -> Unit,
    onHideActionedChange: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Add tab") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = {
                    expanded = false
                    onAddGroup()
                },
            )
            DropdownMenuItem(
                text = { Text(if (layout == NoteLayout.GRID) "Show as list" else "Show as grid") },
                leadingIcon = {
                    Icon(
                        if (layout == NoteLayout.GRID) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                        contentDescription = null,
                    )
                },
                onClick = {
                    expanded = false
                    onToggleLayout()
                },
            )
            HorizontalDivider()
            // A toggle, so the menu stays open and you can see the switch flip.
            DropdownMenuItem(
                text = { Text("Hide actioned notes") },
                leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                trailingIcon = {
                    Switch(
                        checked = hideActioned,
                        onCheckedChange = null,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                },
                onClick = { onHideActionedChange(!hideActioned) },
            )
        }
    }
}
