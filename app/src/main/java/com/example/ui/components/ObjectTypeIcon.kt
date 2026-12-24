package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CropOriginal
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.model.VaultItemType

/**
 * Unified monochrome Material icon mapping for all NetNot item & object types.
 * Replaces raw emoji glyphs so every screen shares a single cohesive visual language.
 */
fun VaultItemType.vectorIcon(): ImageVector = when (this) {
    VaultItemType.NOTE -> Icons.Outlined.Description
    VaultItemType.TASK -> Icons.Outlined.CheckCircle
    VaultItemType.VOICE -> Icons.Outlined.Mic
    VaultItemType.CAPTURE -> Icons.Outlined.CropOriginal
    VaultItemType.PAGE -> Icons.Outlined.Article
    VaultItemType.BOOKMARK -> Icons.Outlined.BookmarkBorder
    VaultItemType.PERSON -> Icons.Outlined.PersonOutline
    VaultItemType.PROJECT -> Icons.Outlined.Folder
    VaultItemType.MEETING -> Icons.Outlined.Groups
}
