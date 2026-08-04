package com.infesto.raindrop.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.infesto.raindrop.data.models.LauncherState
import com.infesto.raindrop.util.drawableToBitmap
import com.infesto.raindrop.viewmodel.LauncherViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageHiddenScreen(viewModel: LauncherViewModel) {
    val hidden by viewModel.hidden.collectAsStateWithLifecycle()
    val appsSnapshot by viewModel.managementAppsSnapshot.collectAsStateWithLifecycle()
    
    val initialSections = remember(appsSnapshot) {
        val initialHidden = appsSnapshot.filter { it.packageName in hidden }.sortedBy { it.label.lowercase() }
        val initialVisible = appsSnapshot.filter { it.packageName !in hidden }.sortedBy { it.label.lowercase() }
        initialHidden to initialVisible
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Manage Hidden Apps") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(onClick = { viewModel.setLauncherState(LauncherState.SETTINGS) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val (hiddenApps, visibleApps) = initialSections

            if (hiddenApps.isNotEmpty()) {
                item {
                    Text(
                        "Currently Hidden",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                items(hiddenApps, key = { "init_hidden_${it.packageName}" }) { app ->
                    HiddenToggleItem(
                        app = app,
                        isHidden = app.packageName in hidden,
                        onToggle = { viewModel.toggleHidden(app.packageName) }
                    )
                }
                item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            }

            val groupedVisible = visibleApps.groupBy { app ->
                val firstChar = app.label.firstOrNull()?.uppercaseChar()
                if (firstChar != null && firstChar.isLetter()) {
                    firstChar.toString()
                } else {
                    "#"
                }
            }.toSortedMap { a, b ->
                if (a == "#") 1 else if (b == "#") -1 else a.compareTo(b)
            }

            groupedVisible.forEach { (header, appGroup) ->
                item(key = "header_$header") {
                    Text(
                        text = header,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                items(appGroup, key = { "init_visible_${it.packageName}" }) { app ->
                    HiddenToggleItem(
                        app = app,
                        isHidden = app.packageName in hidden,
                        onToggle = { viewModel.toggleHidden(app.packageName) }
                    )
                }
            }
        }
    }
}

@Composable
fun HiddenToggleItem(
    app: com.infesto.raindrop.data.models.AppInfo,
    isHidden: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        onClick = onToggle,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val bitmap = remember(app.icon) { app.icon?.let { drawableToBitmap(it) } }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = app.label,
                modifier = Modifier.weight(1f),
                fontSize = 16.sp
            )
            Checkbox(
                checked = isHidden,
                onCheckedChange = { onToggle() }
            )
        }
    }
}
