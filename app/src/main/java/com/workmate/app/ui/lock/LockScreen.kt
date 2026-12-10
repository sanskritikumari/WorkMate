package com.workmate.app.ui.lock

import androidx.compose.ui.res.stringResource
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

const val LOCK_AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

fun canUseAppLock(activity: android.content.Context): Boolean =
    BiometricManager.from(activity).canAuthenticate(LOCK_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

fun showUnlockPrompt(activity: FragmentActivity, title: String, onSuccess: () -> Unit, onError: (String) -> Unit = {}) {
    val subtitle = activity.getString(com.workmate.app.R.string.lock_prompt_subtitle)
    val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onError(errString.toString())
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(LOCK_AUTHENTICATORS)
            .build()
    )
}

@Composable
fun LockScreen(userName: String, onUnlocked: () -> Unit, onSignOut: () -> Unit) {
    val activity = LocalContext.current as FragmentActivity
    val unlock = {
        if (canUseAppLock(activity)) showUnlockPrompt(activity, activity.getString(com.workmate.app.R.string.lock_prompt_title), onUnlocked)
        else onUnlocked()   // the screen lock was removed from the phone: nothing to verify against
    }
    LaunchedEffect(Unit) { unlock() }
    Column(
        Modifier.fillMaxSize().padding(32.dp).testTag("lock_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Icon(Icons.Outlined.Fingerprint, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(com.workmate.app.R.string.lock_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(com.workmate.app.R.string.lock_signed_in_as, userName), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = unlock, modifier = Modifier.testTag("unlock_button")) { Text(stringResource(com.workmate.app.R.string.lock_unlock)) }
        TextButton(onClick = onSignOut) { Text(stringResource(com.workmate.app.R.string.lock_sign_out_instead)) }
    }
}
