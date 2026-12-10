package com.example.btsallot.presentation.viewmodels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.btsallot.domain.model.User
import com.example.btsallot.domain.model.UserRoles
import com.example.btsallot.domain.repository.AuthRepository
import com.example.btsallot.domain.repository.DutyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

@HiltViewModel
class SessionSyncViewModel @Inject constructor(
    private val dutyRepository: DutyRepository,
    private val authRepository: AuthRepository
): ViewModel() {
    private var dutiesJob: Job? = null
    private var applicationsJob: Job? = null
    private var usersJob: Job? = null
    private var activeUserId: String? = null

    fun startListener(user: User){
        val isAdmin = user.role == UserRoles.ADMIN

        if (activeUserId == user.uid &&
            dutiesJob?.isActive == true &&
            applicationsJob?.isActive == true &&
            (!isAdmin || usersJob?.isActive == true)
            ){
            return
        }
        stop()
        activeUserId = user.uid

        //Normal calendar data: current month + next month only
        val startDate = YearMonth.now().atDay(1).toString()
        val endDate = YearMonth.now().plusMonths(1).atEndOfMonth()
            .toString()

        dutiesJob = dutyRepository.listenToDutyUpdates(startDate = startDate, endDate = endDate)
            .catch {error ->
                Log.e("Firestore Sync", "Duty listener failed", error)
            }.launchIn(viewModelScope)
        if (isAdmin){
            startAdminSync(historyBefore = startDate)
        }
        else{
            startVolunteerSync(user.uid)
        }
    }

    private fun startVolunteerSync(userId: String){
        applicationsJob = dutyRepository.listenToUserApplications(userId)
            .catch { error->
                Log.e("Firestore Sync", "User application listener failed", error)
            }.launchIn(viewModelScope)
    }

    private fun startAdminSync(historyBefore: String){
         applicationsJob = dutyRepository.listenToApplications().catch { error->
             Log.e("Firestore Sync", "User application listener failed", error)
         }
            .launchIn(viewModelScope)

        usersJob = authRepository.listenToUsers()
            .catch{ error->
                Log.e("Firestore Sync", "User listener failed", error)
            }.launchIn(viewModelScope)

        viewModelScope.launch {
            dutyRepository.syncDutyHistoryOnce(historyBefore)
        }
    }

    //Called only when user opens previous month calendar
    fun loadPastMonth(yearMonth: YearMonth){
        if (!yearMonth.isBefore(YearMonth.now())) return
        viewModelScope.launch {
            dutyRepository.fetchDutiesForMonth(
                startDate = yearMonth.atDay(1).toString(),
                endDate = yearMonth.atEndOfMonth().toString()
            )
            Log.d("Firestore Sync", "Fetch past month:")
        }
    }

     fun stop() {
         Log.e("Firestore Sync", "Session sync stop called")
        dutiesJob?.cancel()
        applicationsJob?.cancel()
        usersJob?.cancel()

        dutiesJob = null
        applicationsJob = null
        usersJob = null
        activeUserId = null
    }

    override fun onCleared() {
        stop()
    }

    fun clearSession() {
        stop()
        viewModelScope.launch {
            dutyRepository.clearLocalSyncData() }
    }
}

// we still have observeDuties function in DutyViewModel which used past 6 months data from Room? We need to change that as well?
//loadPastMonths function can be in a different viewmodel?
//applications getting deleted even when offline
