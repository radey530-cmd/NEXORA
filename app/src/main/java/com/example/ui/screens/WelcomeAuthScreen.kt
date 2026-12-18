package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.NexoraOrbitalLogo
import com.example.ui.components.SoundMuteChip
import com.example.ui.theme.LocalNexoraColors
import com.example.ui.theme.NexoraCyan
import com.example.ui.theme.NexoraDeepNavy
import com.example.ui.theme.NexoraEmeraldNeon
import com.example.ui.theme.NexoraEmeraldPrimary
import com.example.ui.theme.NexoraViolet

private enum class AuthPanelMode { WELCOME, SIGN_IN, SIGN_UP, RESET }

@Composable
fun WelcomeAuthScreen(
    isCloudConfigured: Boolean,
    isLoading: Boolean,
    feedbackMessage: String?,
    isSoundMuted: Boolean,
    onToggleSoundMute: () -> Unit,
    onSignIn: (String, String) -> Unit,
    onSignUp: (String, String, String, String) -> Unit,
    onResetPassword: (String) -> Unit,
    onEnterGuestLocalMode: () -> Unit,
    onClearFeedback: () -> Unit
) {
    var mode by remember { mutableStateOf(AuthPanelMode.WELCOME) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    val ext = LocalNexoraColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NexoraDeepNavy)
            .drawBehind {
                // Cosmic radial glow behind emblem & horizon
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x4435E05A), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.width * 0.68f
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x337A5CFF), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.85f),
                        radius = size.width * 0.55f
                    )
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                SoundMuteChip(isMuted = isSoundMuted, onToggle = onToggleSoundMute)
            }

            Spacer(modifier = Modifier.height(16.dp))
            NexoraOrbitalLogo(size = 96.dp)
            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = "NEXORA",
                style = MaterialTheme.typography.displayLarge,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Next-Generation Messenger",
                style = MaterialTheme.typography.labelLarge,
                color = NexoraEmeraldNeon
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.welcome_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFB5C7DD),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Feature badges matching mockup top-right
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                FeaturePill(Icons.Rounded.Shield, "E2EE")
                FeaturePill(Icons.Rounded.Bolt, "Realtime")
                FeaturePill(Icons.Rounded.WifiTethering, "Nearby Air")
            }

            if (!isCloudConfigured) {
                Spacer(modifier = Modifier.height(14.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0x28FFB020)),
                    border = BorderStroke(1.dp, ext.warning),
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.supabase_not_configured),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFFFE0A3),
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!feedbackMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0x3319C2FF),
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = feedbackMessage,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onClearFeedback) {
                            Text("OK", color = NexoraEmeraldNeon)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (mode) {
                    AuthPanelMode.WELCOME -> {
                        Button(
                            onClick = { mode = AuthPanelMode.SIGN_UP },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("welcome_create_account_btn"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary)
                        ) {
                            Text(
                                text = stringResource(R.string.create_account),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(
                            onClick = { mode = AuthPanelMode.SIGN_IN },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("welcome_sign_in_btn"),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.5.dp, NexoraEmeraldPrimary)
                        ) {
                            Text(
                                text = stringResource(R.string.sign_in),
                                style = MaterialTheme.typography.titleMedium,
                                color = NexoraEmeraldNeon
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        TextButton(
                            onClick = onEnterGuestLocalMode,
                            modifier = Modifier.testTag("welcome_guest_local_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.guest_local_mode),
                                color = Color(0xFF9FB0C7)
                            )
                        }
                    }

                    AuthPanelMode.SIGN_IN -> {
                        AuthCard {
                            Text(
                                text = stringResource(R.string.sign_in),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text(stringResource(R.string.email_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Email, null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signin_email_input")
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(stringResource(R.string.password_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Toggle password visibility"
                                        )
                                    }
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signin_password_input")
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = { onSignIn(email, password) },
                                enabled = !isLoading && email.isNotBlank() && password.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("signin_submit_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary)
                            ) {
                                if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                else Text(stringResource(R.string.sign_in), color = Color.White)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(onClick = { mode = AuthPanelMode.RESET }) {
                                    Text(stringResource(R.string.forgot_password), color = NexoraCyan)
                                }
                                TextButton(onClick = { mode = AuthPanelMode.SIGN_UP }) {
                                    Text(stringResource(R.string.create_account), color = NexoraEmeraldNeon)
                                }
                            }
                        }
                    }

                    AuthPanelMode.SIGN_UP -> {
                        AuthCard {
                            Text(
                                text = stringResource(R.string.create_account),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            OutlinedTextField(
                                value = fullName,
                                onValueChange = { fullName = it },
                                label = { Text(stringResource(R.string.full_name_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Person, null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signup_fullname_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it.filter { ch -> ch.isLetterOrDigit() || ch == '_' } },
                                label = { Text(stringResource(R.string.username_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Person, null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signup_username_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text(stringResource(R.string.email_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Email, null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signup_email_input")
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(stringResource(R.string.password_label)) },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("signup_password_input")
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Button(
                                onClick = { onSignUp(email, password, fullName, username) },
                                enabled = !isLoading && email.isNotBlank() && password.length >= 8 && username.length >= 3,
                                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("signup_submit_btn"),
                                colors = ButtonDefaults.buttonColors(containerColor = NexoraEmeraldPrimary)
                            ) {
                                if (isLoading) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White)
                                else Text(stringResource(R.string.create_account), color = Color.White)
                            }
                            TextButton(onClick = { mode = AuthPanelMode.SIGN_IN }) {
                                Text(stringResource(R.string.sign_in), color = NexoraEmeraldNeon)
                            }
                        }
                    }

                    AuthPanelMode.RESET -> {
                        AuthCard {
                            Text(stringResource(R.string.forgot_password), style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text(stringResource(R.string.email_label)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onResetPassword(email) },
                                enabled = !isLoading && email.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Text("Send Reset Email")
                            }
                            TextButton(onClick = { mode = AuthPanelMode.SIGN_IN }) {
                                Text("Back to Sign In")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeaturePill(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFF132238),
        border = BorderStroke(1.dp, Color(0xFF284266))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = NexoraEmeraldNeon, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun AuthCard(content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111D31)),
        border = BorderStroke(1.dp, Color(0xFF273A59)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            content()
        }
    }
}
