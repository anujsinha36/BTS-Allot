package com.example.btsallot.presentation.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.btsallot.domain.model.Duty
import com.example.btsallot.domain.utils.fromMinutes
import com.example.btsallot.domain.utils.isUpcomingOrOngoing
import com.example.btsallot.presentation.designsystem.calendar.CalendarTitle
import com.example.btsallot.presentation.designsystem.calendar.Day
import com.example.btsallot.presentation.designsystem.calendar.DaysOfWeekTitle
import com.example.btsallot.presentation.designsystem.calendar.DutyListCard
import com.example.btsallot.presentation.designsystem.calendar.LegendRow
import com.example.btsallot.presentation.designsystem.dialogBox.ApplyConfirmationDialog
import com.example.btsallot.presentation.designsystem.scaffold.AppScaffold
import com.example.btsallot.presentation.designsystem.scaffold.BottomNavItem
import com.example.btsallot.presentation.theme.BTSAllotTheme
import com.example.btsallot.presentation.theme.Blue600
import com.example.btsallot.presentation.theme.BlueLight
import com.example.btsallot.presentation.theme.FullText
import com.example.btsallot.presentation.theme.StatusApplied
import com.example.btsallot.presentation.theme.StatusAvailable
import com.example.btsallot.presentation.theme.StatusFull
import com.example.btsallot.presentation.theme.SurfaceWhite
import com.example.btsallot.presentation.theme.TextPrimary
import com.example.btsallot.presentation.theme.TextSecondary
import com.example.btsallot.presentation.theme.TextTertiary
import com.example.btsallot.presentation.theme.dimensions
import com.kizitonwose.calendar.compose.*
import com.kizitonwose.calendar.core.CalendarDay
import com.kizitonwose.calendar.core.OutDateStyle
import com.kizitonwose.calendar.core.daysOfWeek
import com.kizitonwose.calendar.core.nextMonth
import com.kizitonwose.calendar.core.previousMonth
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun BTSCalenderScreen(
    duties: List<Duty>,
    user: String,
    onDateClicked: (LocalDate) -> Unit = {},
    onDutyClicked: (String) -> Unit = {},
    appliedDutyId: Set<String>,
    onDutyApplyClicked: (Duty) -> Unit = {},
    onNavigation: ((BottomNavItem) -> Unit)?,
    onVisibleMonthChanged: (YearMonth) -> Unit = {}
){
    val currentMonth = remember { YearMonth.now() }
    val startMonth = remember { currentMonth.minusMonths(6) }
    val endMonth = remember { currentMonth.plusMonths(1) }
    val daysOfWeek = remember { daysOfWeek(firstDayOfWeek = DayOfWeek.SUNDAY) }
    val selectedDate = remember { mutableStateOf<CalendarDay?>(null) }

    var dutyToApply by remember { mutableStateOf<Duty?>(null) }


    // Groups the list of duties into a Map (folders) for instant lookup by date.
    // 'remember(duties)' ensures the sorting only happens when the duty list changes.
    val dutiesByDate = remember(duties) {
        duties.groupBy { it.date }
    }

    //see if this can be placed somewhere else
    val dateFormatter = remember {
        DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.getDefault())
    }


    val state = rememberCalendarState(
        startMonth = startMonth,
        endMonth = endMonth,
        firstVisibleMonth = currentMonth,
        firstDayOfWeek = daysOfWeek.first(),
        outDateStyle = OutDateStyle.EndOfRow
    )
    val coroutineScope = rememberCoroutineScope()
    val visibleMonth = state.firstVisibleMonth

    //reacts only when month changes
    LaunchedEffect(visibleMonth.yearMonth) {
        selectedDate.value = null
        onVisibleMonthChanged(visibleMonth.yearMonth)
    }

    AppScaffold(
        currentScreen = BottomNavItem.Calendar,
        onNavigate = onNavigation
    ){paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize().padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = MaterialTheme.dimensions.medium).
                verticalScroll(state = rememberScrollState()),
        ){
            Column(modifier = Modifier.fillMaxWidth()
            .padding(horizontal = MaterialTheme.dimensions.small)
            ) {
                Text(
                    text = "Hello, $user \uD83D\uDC4B",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(MaterialTheme.dimensions.extraSmall))
                Text(text = "Let's make this month count.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryFixed
                )
            }

           // Spacer(modifier = Modifier.padding(vertical = 5.dp))
            Spacer(modifier = Modifier.height(MaterialTheme.dimensions.medium))
            CalendarTitle(
                currentMonth = visibleMonth.yearMonth,
                modifier = Modifier.padding(
                    vertical = MaterialTheme.dimensions.small,
                    horizontal = MaterialTheme.dimensions.extraSmall
                ),
                goToPrevious = {
                    coroutineScope.launch {
                        state.animateScrollToMonth(visibleMonth.yearMonth.previousMonth)
                    }
                },
                goToNext = {
                    coroutineScope.launch {
                        state.animateScrollToMonth(visibleMonth.yearMonth.nextMonth)

                    }
                }
            )
            HorizontalCalendar(
                modifier = Modifier.padding(horizontal = MaterialTheme.dimensions.small),
                state = state,
                dayContent = {day->
                    val dayDuties = dutiesByDate[day.date.toString()] ?: emptyList()
                    val dayColor = when {
                        // 1. If there are no duties at all
                        dayDuties.isEmpty() -> Color.Transparent

                        // 2. If the user has applied to ANY duty on this day (High Priority)
                        dayDuties.any { appliedDutyId.contains(it.id) } -> StatusApplied

                        // 3. If ALL duties for the day are full
                        dayDuties.all { it.btsReservedCount >= it.btsRequired } -> StatusFull

                        // 4. Otherwise, duties are available (hasDuty = true)
                        else -> StatusAvailable
                    }
                    Day(day, selectedDate.value == day,
                        duties = dayDuties,
                        onClick = {clicked->
                            selectedDate.value = clicked
                            onDateClicked(clicked.date)
                        },
                        color = dayColor    )
                },
                monthHeader = {
                    DaysOfWeekTitle(daysOfWeek)
                }
            )
            Spacer(modifier = Modifier.height(MaterialTheme.dimensions.small))
            LegendRow()
            Spacer(modifier = Modifier.height(MaterialTheme.dimensions.large))

            selectedDate.value?.let { clicked ->
                val formattedDate = clicked.date.format(dateFormatter)
                val selectedDateDuties = dutiesByDate[clicked.date.toString()]

                if (selectedDateDuties.isNullOrEmpty()) {
                    Text(
                        text = "No duties on this date",
                        style = MaterialTheme.typography.labelMedium,
                        color = Blue600
                    )
                } else {
                    Text(
                        text = "Duties on $formattedDate",
                        style = MaterialTheme.typography.labelMedium,
                        color = Blue600
                    )
                    Spacer(modifier = Modifier.height(MaterialTheme.dimensions.small))

                    selectedDateDuties.forEach { duty ->
                        DutyListCard(
                            duty = duty,
                            onDutyApplyClick = {
                               // onDutyApplyClicked(duty)
                                dutyToApply = duty
                                               },
                            appliedDutyId = appliedDutyId,
                            onDutyClick = onDutyClicked
                        )
                    }
                }
            }

        }
    }
    dutyToApply?.let { duty ->
        ApplyConfirmationDialog(
            onDismiss = {dutyToApply = null},
            onConfirm = {
                dutyToApply = null
                onDutyApplyClicked(duty)
            }
        )
    }

}


@Preview(showBackground = true)
@Composable
fun PreviewBTSCalenderScreen(){
    BTSAllotTheme {
        val duty = Duty(
            id = "2026-09-19_City_Level_Daimoku",
            date = "2026-09-19",
            meetingName = "City Level Daimoku",
            startMinutes = 600,
            endMinutes = 780,
            btsRequired = 2,
            btsReservedCount = 1,
            location = "BLR Kaikan",
            notes = null
        )
        BTSCalenderScreen(
            duties = listOf(duty),
            user = "Anuj",
            appliedDutyId = mutableSetOf(),
            onNavigation = {}
        )
//        DutyListCard(
//            duty = duty,
//            onDutyApplyClick = {},
//            appliedDutyId = emptySet(),
//        )
    }
}


//best approach if we have same viewmodel across multiple screens?
