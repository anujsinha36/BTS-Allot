package com.example.btsallot.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.btsallot.domain.model.UserRoles
import com.example.btsallot.presentation.designsystem.scaffold.BottomNavItem
import com.example.btsallot.presentation.screens.DashboardScreenContainer
import com.example.btsallot.presentation.screens.VolunteersListScreen
import com.example.btsallot.presentation.screens.VolunteersListScreenContainer
import com.example.btsallot.presentation.screens.home.HomeScreen
import com.example.btsallot.presentation.screens.authenticate.LoginScreen
import com.example.btsallot.presentation.screens.authenticate.MemberIdScreen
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

   // val authCurrentUser = Firebase.auth.currentUser
    val authViewModel: AuthViewModel = hiltViewModel()
    val authState by authViewModel.authState.collectAsStateWithLifecycle()

//has the user got past the member ID screen?
    var memberIdDone by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(authState) {
        val user = (authState as? AuthState.Success)?.user

        if(user != null){
            sessionSyncViewModel.startListener(user)
        }
        else sessionSyncViewModel.stop()
    }

    // one logout action shared by both graphs
    val onLogout: () -> Unit = {
        memberIdDone = false
        sessionSyncViewModel.clearSession()
        authViewModel.signOutWithGoogle()
    }

    val user = (authState as? AuthState.Success)?.user
    when{
        user == null -> LoginScreen(
            onSignInSuccess = {},
            viewModel = authViewModel
        )
        !memberIdDone -> MemberIdScreen(
            onContinue = {},
            onSkip = { memberIdDone = true}
        )

        user.role == UserRoles.ADMIN -> AdminGraph(
            authViewModel = authViewModel,
            onLogout = onLogout
        )

        else -> BtsGraph(
            authViewModel = authViewModel,
            syncViewModel = sessionSyncViewModel,
            destination = destination,
            onLogout = onLogout
        )
    }
}
