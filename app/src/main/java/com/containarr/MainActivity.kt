package com.containarr

import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.containarr.ui.theme.ContainarrTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { ContainarrTheme { ContainarrApp() } }
    }
}

enum class DashboardTab(val label: String) { Apps("Apps"), Containers("Containers"), Proxies("Proxies"), Firewall("Firewall"), Settings("Settings") }

@Composable
fun ContainarrApp() {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending?.complete(granted)
        pending = null
    }
    val session = remember {
        AppSession(context.applicationContext) { name ->
            val result = pending ?: CompletableDeferred<Boolean>().also {
                pending = it
                permission.launch(name)
            }
            result.await()
        }
    }
    LaunchedEffect(Unit) { session.restore() }
    when (val route = session.route) {
        SessionRoute.Loading -> LoadingScreen("Connecting…")
        SessionRoute.Server -> ServerSetupScreen(session)
        is SessionRoute.Credentials -> CredentialsScreen(session, route.onboardingRequired)
        SessionRoute.Dashboard -> DashboardScreen(session)
    }
}

@Composable
private fun LoadingScreen(label: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.containarr_logo), "Containarr", Modifier.size(72.dp))
        Spacer(Modifier.height(20.dp))
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ServerSetupScreen(session: AppSession) {
    val scope = rememberCoroutineScope()
    FormPage(Modifier.safeDrawingPadding()) {
        BrandHeader("Connect to Containarr", "Add the address of your server to get started.")
        FormSection("Server") {
            OutlinedTextField(
                value = session.serverInput,
                onValueChange = { session.serverInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Server URL") },
                placeholder = { Text("https://containarr.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { scope.launch { session.verifyServer() } }),
            )
            Text("Use a domain or local address, such as http://192.168.0.100.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        session.errorMessage?.let { ErrorText(it) }
        Button(
            onClick = { scope.launch { session.verifyServer() } },
            enabled = !session.isWorking && session.serverInput.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (session.isWorking) "Checking Server…" else "Continue")
            Spacer(Modifier.weight(1f))
            if (session.isWorking) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CredentialsScreen(session: AppSession, onboardingRequired: Boolean) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    fun submit() {
        if (submitting || session.username.isBlank() || password.isEmpty()) return
        submitting = true
        session.errorMessage = null
        scope.launch {
            try { session.authenticate(session.username, password, onboardingRequired) }
            catch (error: Exception) { session.errorMessage = error.localizedMessage }
            submitting = false
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (onboardingRequired) "Setup" else "Sign In") },
            navigationIcon = { TextButton(onClick = session::changeServer) { Text("Server") } },
        )
    }) { padding ->
        FormPage(Modifier.padding(padding), title = null) {
            BrandHeader(
                if (onboardingRequired) "Create an Account" else "Welcome Back",
                if (onboardingRequired) "Set up the administrator for this server." else "Sign in to manage your server.",
            )
            FormSection("Account") {
                OutlinedTextField(
                    session.username, { session.username = it }, Modifier.fillMaxWidth(),
                    label = { Text("Username") }, leadingIcon = { Icon(Icons.Default.Person, null) },
                    singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    password, { password = it }, Modifier.fillMaxWidth(),
                    label = { Text("Password") }, leadingIcon = { Icon(Icons.Default.Lock, null) },
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(Icons.Default.Info, if (showPassword) "Hide password" else "Show password")
                        }
                    },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                )
                Text(
                    if (onboardingRequired) "Use at least 8 characters. Usernames must be 3–64 characters." else session.serverInput,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            session.errorMessage?.let { ErrorText(it) }
            Button(onClick = { submit() }, enabled = !submitting && session.username.isNotBlank() && password.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                Text(if (submitting) if (onboardingRequired) "Creating Account…" else "Signing In…" else if (onboardingRequired) "Create Account" else "Sign In")
                Spacer(Modifier.weight(1f))
                if (submitting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.AutoMirrored.Filled.ArrowForward, null)
            }
        }
    }
}

@Composable
private fun BrandHeader(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.containarr_logo), "Containarr", Modifier.size(72.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(subtitle, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DashboardScreen(session: AppSession) {
    var selected by remember { mutableStateOf(DashboardTab.Apps) }
    Scaffold(bottomBar = {
        NavigationBar {
            DashboardTab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = selected == tab,
                    onClick = { selected = tab },
                    icon = {
                        Icon(
                            when (tab) {
                                DashboardTab.Apps -> Icons.Default.Home
                                DashboardTab.Containers -> Icons.AutoMirrored.Filled.List
                                DashboardTab.Proxies -> Icons.AutoMirrored.Filled.Send
                                DashboardTab.Firewall -> Icons.Default.Lock
                                DashboardTab.Settings -> Icons.Default.Settings
                            }, tab.label,
                        )
                    },
                    label = { Text(tab.label) },
                )
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            when (selected) {
                DashboardTab.Apps -> AppsScreen(session)
                DashboardTab.Containers -> ContainersScreen(session)
                DashboardTab.Proxies -> ProxiesScreen(session)
                DashboardTab.Firewall -> FirewallScreen(session)
                DashboardTab.Settings -> SettingsScreen(session)
            }
        }
    }
}
