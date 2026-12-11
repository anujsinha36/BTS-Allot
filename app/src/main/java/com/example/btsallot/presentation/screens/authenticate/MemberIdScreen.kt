package com.example.btsallot.presentation.screens.authenticate

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.btsallot.presentation.designsystem.buttons.PrimaryButton
import com.example.btsallot.presentation.designsystem.scaffold.AppScaffold
import com.example.btsallot.presentation.designsystem.textfields.InputTextField
import com.example.btsallot.presentation.theme.dimensions

@Composable
fun MemberIdScreen(
    onContinue: () -> Unit,   // no logic yet, NavGraph passes {}
    onSkip: () -> Unit        // moves on to the role graph
) {
    var memberId by remember { mutableStateOf("") }

    AppScaffold(title = "Member ID") { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(MaterialTheme.dimensions.medium)
        ) {
            InputTextField(
                label = "Member ID",
                value = memberId,
                onValueChange = { memberId = it }
            )
            Spacer(modifier = Modifier.height(MaterialTheme.dimensions.medium))
            PrimaryButton(
                onClick = onContinue,
                text = "Continue",
                enabled = memberId.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.weight(1f))   // pushes Skip to the bottom

            TextButton(
                onClick = onSkip,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text("Skip") }
        }
    }
}