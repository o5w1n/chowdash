package com.chowdash.customer.feature.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.chowdash.core.designsystem.components.ChowDashPrimaryButton
import com.chowdash.core.designsystem.theme.ChowDashColors
import com.chowdash.customer.R

/**
 * First screen shown when the customer app opens: logo, one line of
 * welcome and the two ways in (start ordering or sign in).
 */
@Composable
fun WelcomeScreen(
    onStartOrdering: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ChowDashColors.CreamBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.weight(1f))

        Image(
            painter = painterResource(R.drawable.chowdash_logo),
            contentDescription = "ChowDash logo",
            modifier = Modifier.width(220.dp),
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = buildAnnotatedString {
                append("Campus meals,\ndelivered ")
                withStyle(SpanStyle(color = ChowDashColors.EmberPrimary)) {
                    append("hot.")
                }
            },
            style = MaterialTheme.typography.headlineMedium,
            color = ChowDashColors.EspressoInk,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Order from your favourite Academic City kitchens.",
            style = MaterialTheme.typography.bodyLarge,
            color = ChowDashColors.MutedInk,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.weight(1f))

        ChowDashPrimaryButton(
            text = "Start ordering",
            onClick = onStartOrdering,
        )

        TextButton(
            onClick = onSignIn,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
        ) {
            Text(
                text = buildAnnotatedString {
                    append("Already have an account? ")
                    withStyle(
                        SpanStyle(
                            color = ChowDashColors.EmberPrimary,
                            fontWeight = FontWeight.Bold,
                        ),
                    ) {
                        append("Sign in")
                    }
                },
                style = MaterialTheme.typography.bodyMedium,
                color = ChowDashColors.MutedInk,
            )
        }
    }
}
