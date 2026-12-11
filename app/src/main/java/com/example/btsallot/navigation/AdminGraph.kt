package com.example.btsallot.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.btsallot.presentation.designsystem.scaffold.BottomNavItem
import com.example.btsallot.presentation.designsystem.scaffold.adminNavItems
import com.example.btsallot.presentation.screens.DashboardScreenContainer
import com.example.btsallot.presentation.screens.VolunteersListScreenContainer
import com.example.btsallot.presentation.screens.calendar.AdminCalendarScreenContainer
import com.example.btsallot.presentation.screens.duty.CreateDutyScreenContainer
import com.example.btsallot.presentation.screens.duty.DutyDetailsScreenContainer
import com.example.btsallot.presentation.screens.profile.ProfileScreenContainer
import com.example.btsallot.presentation.viewmodels.AuthViewModel

@Composable
fun AdminGraph(authViewModel: AuthViewModel,
               onLogout: () -> Unit){

    val navController = rememberNavController()
    val onNavigate: (BottomNavItem) -> Unit = { item ->
        val route = when (item) {
            BottomNavItem.Calendar -> Screens.CalendarScreen
            BottomNavItem.Dashboard -> Screens.DashboardScreen
            BottomNavItem.BTSList -> Screens.VolunteerListScreen
            BottomNavItem.Profile -> Screens.ProfileScreen
            else -> Screens.CalendarScreen    // Duties: BTS never see this tab
        }
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    NavHost(navController = navController,
        startDestination = Screens.CalendarScreen){

        composable<Screens.CalendarScreen>{
            AdminCalendarScreenContainer(
                onNavigation = onNavigate,
                onDateClicked = {navController.navigate(Screens.CreateDutyScreen(it.toString()))},
                onCreateTemplate = {navController.navigate(Screens.TemplateScreen)},
                onDutyClick = {navController.navigate(Screens.AdminDutyDetailsScreen(it))},
            )
        }

        composable<Screens.TemplateScreen> {
            CreateDutyScreenContainer(
                onSaveClick = {navController.popBackStack() },
                onBackClick = {navController.popBackStack() },
                isTemplate = true,
                dateFromCalendar = null
            )
        }

        composable<Screens.CreateDutyScreen> {
            val args = it.toRoute<Screens.CreateDutyScreen>()
            CreateDutyScreenContainer(
                dateFromCalendar = java.time.LocalDate.parse(args.date),
                onSaveClick = {navController.popBackStack() },
                onBackClick = {navController.popBackStack() },
                isTemplate = false
            )
        }

        composable<Screens.AdminDutyDetailsScreen>{
            val args = it.toRoute<Screens.AdminDutyDetailsScreen>()
            DutyDetailsScreenContainer(
                dutyId = args.dutyId,
                isAdmin = true,
                authViewModel = authViewModel,
                onBackClick = {navController.popBackStack() }
            )
        }

        composable<Screens.DashboardScreen> {
            DashboardScreenContainer(onNavigation = onNavigate)
        }

        composable<Screens.VolunteerListScreen> {
            VolunteersListScreenContainer(onNavigation = onNavigate)
        }

        composable<Screens.ProfileScreen> {
            ProfileScreenContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate,
                onLogout = onLogout,
                bottomNavItem = adminNavItems
            )
        }
    }
}