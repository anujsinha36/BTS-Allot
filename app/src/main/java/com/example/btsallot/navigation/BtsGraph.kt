package com.example.btsallot.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.btsallot.presentation.designsystem.scaffold.BottomNavItem
import com.example.btsallot.presentation.screens.calendar.BTSCalendarScreenContainer
import com.example.btsallot.presentation.screens.duty.DutyDetailsScreenContainer
import com.example.btsallot.presentation.screens.duty.MyDutiesContainer
import com.example.btsallot.presentation.screens.profile.ProfileScreenContainer
import com.example.btsallot.presentation.viewmodels.AuthViewModel
import com.example.btsallot.presentation.viewmodels.SessionSyncViewModel

@Composable
fun BtsGraph(
    authViewModel: AuthViewModel,
    syncViewModel: SessionSyncViewModel,
    destination: String?,
    onLogout: () -> Unit
){
    val navController = rememberNavController()

    val onNavigate: (BottomNavItem) -> Unit = {item->
        val route = when(item){
            BottomNavItem.Calendar -> Screens.BTSCalendarScreen
            BottomNavItem.Duties -> Screens.MyDutiesScreen
            BottomNavItem.Profile -> Screens.ProfileScreen
            else -> Screens.BTSCalendarScreen
        }
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Automatically navigate to BTSCalendarScreen if notification was tapped while app was running
    LaunchedEffect(destination) {
        if (destination == "calendar") {
            navController.navigate(Screens.BTSCalendarScreen) {
                popUpTo(Screens.BTSCalendarScreen) {
                    inclusive = false }
                launchSingleTop = true
            }
        }
    }

    NavHost(navController = navController,
        startDestination = Screens.BTSCalendarScreen){

        composable<Screens.BTSCalendarScreen> {
            BTSCalendarScreenContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate,
                onDutyClick = {navController.navigate(Screens.BTSDetailsScreen(it))},
                onVisibleMonthChanged = syncViewModel::loadPastMonth
            )
        }

        composable<Screens.MyDutiesScreen> {
            MyDutiesContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate
            )
        }

        composable<Screens.BTSDetailsScreen> {
            val args = it.toRoute<Screens.BTSDetailsScreen>()

            DutyDetailsScreenContainer(
                dutyId = args.dutyId,
                isAdmin = false,
                authViewModel = authViewModel,
                onBackClick = {navController.popBackStack() }
            )
        }

        composable<Screens.ProfileScreen>{
            ProfileScreenContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate,
                onLogout = onLogout
            )
        }
    }
}