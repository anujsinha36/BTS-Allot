package com.example.btsallot.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.btsallot.presentation.designsystem.scaffold.BottomNavItem
import com.example.btsallot.presentation.screens.DashboardScreenContainer
import com.example.btsallot.presentation.screens.VolunteersListScreen
import com.example.btsallot.presentation.screens.VolunteersListScreenContainer
import com.example.btsallot.presentation.screens.home.HomeScreen
import com.example.btsallot.presentation.screens.authenticate.LoginScreen
import com.example.btsallot.presentation.screens.calendar.AdminCalendarScreenContainer
import com.example.btsallot.presentation.screens.calendar.BTSCalendarScreenContainer
import com.example.btsallot.presentation.screens.duty.CreateDutyScreenContainer
import com.example.btsallot.presentation.screens.duty.DutyDetailsScreenContainer
import com.example.btsallot.presentation.screens.duty.MyDutiesContainer
import com.example.btsallot.presentation.screens.profile.ProfileScreenContainer
import com.example.btsallot.presentation.viewmodels.AuthState
import com.example.btsallot.presentation.viewmodels.AuthViewModel
import com.example.btsallot.presentation.viewmodels.SessionSyncViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth


@Composable
fun NavGraph(
    destination : String? = null,
    sessionSyncViewModel: SessionSyncViewModel
){
    val navController = rememberNavController()
    val authCurrentUser = Firebase.auth.currentUser

    val authViewModel: AuthViewModel = hiltViewModel()
    val onNavigate: (BottomNavItem) -> Unit = {item->
        val route = when(item){
            BottomNavItem.Calendar -> Screens.CalendarScreen
            BottomNavItem.Duties -> Screens.MyDutiesScreen
            BottomNavItem.Profile -> Screens.ProfileScreen
        }
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) {
                saveState = true
            }

            launchSingleTop = true
            restoreState = true
        }

    }

    val authState by authViewModel.authState.collectAsStateWithLifecycle()

    LaunchedEffect(authState) {
        val user = (authState as? AuthState.Success)?.user

        if(user != null){
            sessionSyncViewModel.startListener(user)
        }
        else sessionSyncViewModel.stop()
    }

    val firstScreen = if (authCurrentUser != null){
        if (destination == "calendar") Screens.BTSCalendarScreen else Screens.CalendarScreen
    }
    else Screens.AuthScreen

    // Automatically navigate to BTSCalendarScreen if notification was tapped while app was running
    LaunchedEffect(destination) {
        if (authCurrentUser != null && destination == "calendar") {
            navController.navigate(Screens.BTSCalendarScreen) {
                popUpTo(Screens.CalendarScreen) { inclusive = false }
            }
        }
    }

    NavHost(navController = navController, startDestination = firstScreen) {

        composable<Screens.AuthScreen> {
            LoginScreen(
                onSignInSuccess = {navController.navigate(Screens.CalendarScreen){
                    popUpTo(Screens.AuthScreen) {
                        inclusive = true
                    }
                } },
                viewModel = authViewModel
            )
        }

        composable<Screens.HomeScreen> {
            HomeScreen()
        }

        composable<Screens.CalendarScreen> {
            AdminCalendarScreenContainer(
                onDateClicked = {navController.navigate(Screens.CreateDutyScreen(it.toString()))},
                onCreateTemplate = {navController.navigate(Screens.TemplateScreen)},
                onBtsScreen = {navController.navigate(Screens.BTSCalendarScreen)},
                onDutyClick = {navController.navigate(Screens.AdminDutyDetailsScreen(it))},
                onDashboardScreen = {navController.navigate(Screens.DashboardScreen)},
                onBtsList = {navController.navigate(Screens.VolunteerListScreen)}
            )
        }
        composable<Screens.BTSCalendarScreen> {
            BTSCalendarScreenContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate,
                onDutyClick = {navController.navigate(Screens.BTSDetailsScreen(it))},
                onVisibleMonthChanged = sessionSyncViewModel::loadPastMonth
            )
        }

        composable<Screens.TemplateScreen> {
            CreateDutyScreenContainer(
                onSaveClick = {navController.popBackStack()
                   // navController.navigate(Screens.CalendarScreen)
                },
                onBackClick = {navController.popBackStack()
                   // navController.navigate(Screens.CalendarScreen)
                },
                isTemplate = true,
                dateFromCalendar = null
            )
        }

        composable<Screens.CreateDutyScreen> {
            val args = it.toRoute<Screens.CreateDutyScreen>()
            CreateDutyScreenContainer(
                dateFromCalendar = java.time.LocalDate.parse(args.date),
                onSaveClick = {navController.popBackStack()
                 //   navController.navigate(Screens.CalendarScreen)
                },
                onBackClick = {navController.popBackStack()
                   // navController.navigate(Screens.CalendarScreen)
                },
                isTemplate = false
            )
        }

        composable<Screens.MyDutiesScreen> {
            MyDutiesContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate
            )
        }

        composable<Screens.AdminDutyDetailsScreen>{
            val args = it.toRoute<Screens.AdminDutyDetailsScreen>()
            DutyDetailsScreenContainer(
                dutyId = args.dutyId,
                isAdmin = true,
                authViewModel = authViewModel,
                onBackClick = {navController.popBackStack()
                  //  navController.navigate(Screens.CalendarScreen)
                }
            )
        }

        composable<Screens.BTSDetailsScreen> {
            val args = it.toRoute<Screens.BTSDetailsScreen>()

            DutyDetailsScreenContainer(
                dutyId = args.dutyId,
                isAdmin = false,
                authViewModel = authViewModel,
                onBackClick = {navController.popBackStack()
                //    navController.navigate(Screens.BTSCalendarScreen)
                }
            )
        }

        composable<Screens.DashboardScreen> {
            DashboardScreenContainer()
        }

        composable<Screens.VolunteerListScreen> {
            VolunteersListScreenContainer()
        }

        composable<Screens.ProfileScreen>{
            ProfileScreenContainer(
                authViewModel = authViewModel,
                onNavigation = onNavigate,
                onLogout = {
                    sessionSyncViewModel.clearSession()
                    authViewModel.signOutWithGoogle()
                    navController.navigate(Screens.AuthScreen) {
                        //check this again for pop logic
                        popUpTo(navController.graph.findStartDestination().id) {
                            inclusive = true
                        }
                    }
                }
            )
        }
    }
}
