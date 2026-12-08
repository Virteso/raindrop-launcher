package com.infesto.raindrop.ui.components

import androidx.compose.animation.*
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun SearchBox(
    query: String,
    onQueryChange: (String) -> Unit,
    focusRequester: FocusRequester,
    innerPadding: PaddingValues,
    isVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
    ) {
        LaunchedEffect(Unit) {
            delay(100.milliseconds)
            focusRequester.requestFocus()
            keyboardController?.show()
        }

        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = innerPadding.calculateTopPadding())
                .focusRequester(focusRequester),
            placeholder = { Text("Search apps...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Clear, contentDescription = "Clear search")
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            // Translucent theme surface so the wallpaper shows through; text follows the theme
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainer.copy(alpha = 0.8f),
                unfocusedContainerColor = colors.surfaceContainer.copy(alpha = 0.6f),
                focusedTextColor = colors.onSurface,
                unfocusedTextColor = colors.onSurface,
                focusedPlaceholderColor = colors.onSurfaceVariant,
                unfocusedPlaceholderColor = colors.onSurfaceVariant,
                focusedLeadingIconColor = colors.onSurface,
                unfocusedLeadingIconColor = colors.onSurface,
                focusedTrailingIconColor = colors.onSurface,
                unfocusedTrailingIconColor = colors.onSurface
            )
        )
    }
}
