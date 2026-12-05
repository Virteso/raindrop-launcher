package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.ui.components.AppCheckRow
import com.infesto.raindrop.ui.components.groupByLetter
import com.infesto.raindrop.viewmodel.LauncherViewModel

@Composable
fun ManageHiddenScreen(viewModel: LauncherViewModel) {
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    val appsSnapshot by viewModel.managementAppsSnapshot.collectAsStateWithLifecycle()
    // Split once on entry so rows don't jump between sections while toggling
    val [initiallyHidden, initiallyVisible] = remember(appsSnapshot) {
        appsSnapshot.partition { it.packageName in hidden }
    }
    val visibleGroups = remember(initiallyVisible) { groupByLetter(initiallyVisible) { it.label } }

    SettingsScaffold("Manage Hidden Apps") {
        if (initiallyHidden.isNotEmpty()) {
            item { SectionTitle("Currently Hidden") }
            items(initiallyHidden, key = { "hidden_${it.packageName}" }) { app ->
                AppCheckRow(app, app.packageName in hidden) { viewModel.toggleHidden(app.packageName) }
            }
            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
        }
        appCheckList(visibleGroups, "visible_", { it.packageName in hidden }) {
            viewModel.toggleHidden(it.packageName)
        }
    }
}
