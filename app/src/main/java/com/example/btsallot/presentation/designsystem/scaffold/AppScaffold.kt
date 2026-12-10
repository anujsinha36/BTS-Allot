package com.example.btsallot.presentation.designsystem.scaffold

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable

@Composable
fun AppScaffold(
    title: String? = null,
    onBackClick: (()-> Unit)? = null,
    onOptionsClick: (() -> Unit)? = null,
    currentScreen: BottomNavItem? = null,
    onNavigate: ((BottomNavItem) -> Unit)? = null,
    snackBarHostState: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit
){
    Scaffold(
        topBar = {BTSTopBar(
            title = title,
            onBackClick = onBackClick,
            onOptionsClick = onOptionsClick
        ) },
        bottomBar = {
            if (currentScreen!= null && onNavigate != null) {
                BTSBottomBar(
                    currentScreen = currentScreen,
                    onNavigate = onNavigate
                )
            }

        },

        snackbarHost = {snackBarHostState?.let {
            SnackbarHost(hostState = it)
        }},
        content = content
    )
}