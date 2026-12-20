package com.nuvio.tv.ui.screens.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import com.nuvio.tv.R

/**
 * Nuvio SVE: the sign-in pane when the build has no official Nuvio server and no own server is
 * connected. Instead of a QR that cannot load (and an error), it offers the two ways on: connect to
 * your own Nuvio server, or carry on without an account.
 */
@Composable
internal fun SveNoBackendPane(
    modifier: Modifier,
    isOnboardingMode: Boolean,
    onConnectOwnServer: () -> Unit,
    onContinueWithoutAccount: () -> Unit,
    initialFocusRequester: FocusRequester
) {
    Column(
        modifier = modifier.padding(horizontal = 40.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            stringResource(R.string.sve_no_backend_title),
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.sve_no_backend_body),
            color = Color.White.copy(alpha = 0.75f),
            fontSize = 16.sp
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onContinueWithoutAccount,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(initialFocusRequester)
        ) {
            Text(
                if (isOnboardingMode) stringResource(R.string.auth_qr_continue_without_account)
                else stringResource(R.string.sve_no_backend_back)
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onConnectOwnServer, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.server_options_connect_custom))
        }
    }
}
