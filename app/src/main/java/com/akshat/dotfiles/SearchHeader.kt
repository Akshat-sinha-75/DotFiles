package com.akshat.dotfiles

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
fun SearchHeader(query: String, change: (String) -> Unit, hint: String,
                 title: @Composable RowScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var focusOnOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    fun close() {
        focus.clearFocus()
        change("")
        expanded = false
    }
    BackHandler(expanded) { close() }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(!expanded, enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                title()
                IconButton({ focusOnOpen = true; expanded = true }) { Icon(Icons.Default.Search, hint) }
            }
        }
        AnimatedVisibility(expanded, enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
            exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()) {
            OutlinedTextField(query, change, Modifier.fillMaxWidth().padding(vertical = 4.dp).focusRequester(requester),
                singleLine = true, shape = CircleShape, placeholder = { Text(hint) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                leadingIcon = { Icon(Icons.Default.Search, null, tint = LocalHighlight.current) },
                trailingIcon = {
                    IconButton({ if (query.isEmpty()) close() else change("") }) {
                        Icon(Icons.Default.Close, if (query.isEmpty()) "Close search" else "Clear search")
                    }
                })
            LaunchedEffect(Unit) { if (focusOnOpen) requester.requestFocus(); focusOnOpen = false }
        }
    }
}
