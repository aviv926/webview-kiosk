package uk.nktnet.webviewkiosk.ui.components.setting.fielditems.webengine

import android.util.Log
import android.webkit.WebView
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uk.nktnet.webviewkiosk.MainActivity
import uk.nktnet.webviewkiosk.R
import uk.nktnet.webviewkiosk.config.Constants
import uk.nktnet.webviewkiosk.config.SystemSettings
import uk.nktnet.webviewkiosk.config.UserSettings
import uk.nktnet.webviewkiosk.config.UserSettingsKeys
import uk.nktnet.webviewkiosk.managers.AuthenticationManager
import uk.nktnet.webviewkiosk.managers.ToastManager
import uk.nktnet.webviewkiosk.ui.components.setting.fields.TextSettingFieldItem
import uk.nktnet.webviewkiosk.ui.screens.settingDefinition
import uk.nktnet.webviewkiosk.utils.webview.MutualTlsCapturePhase
import uk.nktnet.webviewkiosk.utils.webview.MutualTlsDiagnosticCapture
import uk.nktnet.webviewkiosk.utils.webview.parseMutualTlsRules
import uk.nktnet.webviewkiosk.utils.webview.validateMutualTls

@Composable
fun MutualTlsSetting() {
    val context = LocalContext.current
    val userSettings = remember { UserSettings(context) }
    val systemSettings = remember { SystemSettings(context) }
    val scope = rememberCoroutineScope()
    val certificateInstallerActivity = LocalActivity.current as? MainActivity
    val settingKey = UserSettingsKeys.WebEngine.MUTUAL_TLS
    val exportLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain"),
        ) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            val source = MutualTlsDiagnosticCapture.file(context)
                            if (!source.isFile) {
                                throw IOException("No mTLS diagnostic log is available.")
                            }
                            val output =
                                context.contentResolver.openOutputStream(uri)
                                    ?: throw IOException(
                                        "Unable to open the selected export file.",
                                    )
                            output.use {
                                MutualTlsDiagnosticCapture.finish(context)
                                source.inputStream().use { input -> input.copyTo(it) }
                            }
                        }
                        ToastManager.show(
                            context,
                            context.getString(R.string.ui_mtls_diagnostics_exported),
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(Constants.APP_SCHEME, "Failed to export mTLS diagnostics", e)
                        ToastManager.show(
                            context,
                            context.getString(
                                R.string.ui_mtls_diagnostics_export_error,
                                e.message,
                            ),
                        )
                    }
                }
            }
        }

    fun startCapture(phase: MutualTlsCapturePhase) {
        if (!AuthenticationManager.canSaveSettings(userSettings)) {
            return
        }
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    MutualTlsDiagnosticCapture.start(context, phase)
                }
                ToastManager.show(
                    context,
                    context.getString(R.string.ui_mtls_diagnostics_capture_started),
                )
            } catch (e: Exception) {
                if (e is CancellationException) {
                    throw e
                }
                Log.e(Constants.APP_SCHEME, "Failed to start mTLS diagnostic capture", e)
                ToastManager.show(
                    context,
                    context.getString(
                        R.string.ui_mtls_diagnostics_capture_error,
                        e.message,
                    ),
                )
            }
        }
    }

    TextSettingFieldItem(
        infoText =
            stringResource(
                settingDefinition(settingKey).descriptionRes,
                stringResource(R.string.app_name),
            ),
        placeholder = stringResource(R.string.ui_mutual_tls_host_placeholder),
        initialValue = userSettings.mutualTls,
        settingKey = settingKey,
        restricted = userSettings.isRestricted(settingKey),
        isMultiline = true,
        validator = ::validateMutualTls,
        validationMessage =
            stringResource(
                R.string.ui_use_one_unique_host_port_keychain_alias_entry_per_line,
            ),
        descriptionFormatter = { value ->
            val count = parseMutualTlsRules(value)?.size ?: 0
            when (count) {
                0 -> "(none)"
                1 -> "1 site"
                else -> "$count sites"
            }
        },
        onSave = { userSettings.mutualTls = it },
        extraContent = { _, _ ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        contentPadding =
                            PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        onClick = {
                            if (!AuthenticationManager.canSaveSettings(userSettings)) {
                                return@Button
                            }
                            val cleared = systemSettings.mutualTlsAliases.clear()
                            try {
                                WebView.clearClientCertPreferences {
                                    scope.launch {
                                        val message =
                                            if (cleared.await()) {
                                                R.string
                                                    .ui_client_certificate_preferences_cleared
                                            } else {
                                                R.string
                                                    .ui_unable_to_clear_client_certificate_preferences
                                            }
                                        ToastManager.show(
                                            context,
                                            context.getString(message),
                                        )
                                    }
                                }
                            } catch (_: Exception) {
                                ToastManager.show(
                                    context,
                                    context.getString(
                                        R.string
                                            .ui_unable_to_clear_client_certificate_preferences,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(
                            text =
                                stringResource(
                                    R.string.ui_clear_certificate_preferences,
                                ),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }

                    Button(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding =
                            PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        onClick = {
                            if (!AuthenticationManager.canSaveSettings(userSettings)) {
                                return@Button
                            }
                            try {
                                if (certificateInstallerActivity != null) {
                                    certificateInstallerActivity
                                        .openClientCertificatePicker()
                                } else {
                                    ToastManager.show(
                                        context,
                                        context.getString(
                                            R.string
                                                .ui_unable_to_open_certificate_file_picker,
                                        ),
                                    )
                                }
                            } catch (_: Exception) {
                                ToastManager.show(
                                    context,
                                    context.getString(
                                        R.string
                                            .ui_unable_to_open_certificate_file_picker,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(
                            text =
                                stringResource(R.string.ui_install_client_certificate),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.ui_mtls_diagnostics_capture_help),
                    style = MaterialTheme.typography.bodySmall,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        modifier = Modifier.weight(1f),
                        onClick = { startCapture(MutualTlsCapturePhase.ForceStop) },
                    ) {
                        Text(stringResource(R.string.ui_mtls_capture_force_stop))
                    }
                    TextButton(
                        modifier = Modifier.weight(1f),
                        onClick = { startCapture(MutualTlsCapturePhase.Reboot) },
                    ) {
                        Text(stringResource(R.string.ui_mtls_capture_reboot))
                    }
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (!AuthenticationManager.canSaveSettings(userSettings)) {
                            return@Button
                        }
                        try {
                            exportLauncher.launch(
                                MutualTlsDiagnosticCapture.exportFileName(context),
                            )
                            AuthenticationManager.bypassAuthForWindow()
                        } catch (e: Exception) {
                            Log.e(
                                Constants.APP_SCHEME,
                                "Failed to launch mTLS diagnostic export",
                                e,
                            )
                            ToastManager.show(
                                context,
                                context.getString(
                                    R.string.ui_mtls_diagnostics_export_error,
                                    e.message,
                                ),
                            )
                        }
                    },
                ) {
                    Text(stringResource(R.string.ui_export_mtls_diagnostics))
                }
            }
        },
    )
}
