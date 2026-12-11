package org.calmaphone.app.features.settings.main

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.R
import org.calmaphone.app.core.system.CrashDiagnosticsHelper
import org.calmaphone.app.core.system.DiagnosticProblemEntry
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.WarningAmber

/**
 * Support diagnostics: the last crashes and abnormal exits recorded for this app (T-131, RB-02,
 * AR-03). Opened by a long press on the version badge of the admin header (T-307); it is not a
 * health warning. The log is read only when the dialog is opened.
 */
@Composable
fun CrashDiagnosticsDialog(
    onDismiss: () -> Unit,
    loadProblems: (Context) -> List<DiagnosticProblemEntry> = { CrashDiagnosticsHelper.getLastProblems(it) }
) {
    val context = LocalContext.current
    val problems = remember { loadProblems(context) }
    CrashDiagnosticsDialogContent(problems = problems, onDismiss = onDismiss)
}

/**
 * The list of [problems], or an empty state when there are none, plus the detail dialog of the
 * selected one with a copy-to-clipboard action.
 */
@Composable
fun CrashDiagnosticsDialogContent(
    problems: List<DiagnosticProblemEntry>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedProblem by remember { mutableStateOf<DiagnosticProblemEntry?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.admin_last_problems_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.admin_last_problems_desc),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        },
        text = {
            if (problems.isEmpty()) {
                Text(
                    text = stringResource(R.string.admin_last_problems_none),
                    color = TextPrimary,
                    fontSize = 15.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    problems.take(MAX_ENTRIES).forEach { problem ->
                        ProblemRow(problem = problem, onClick = { selectedProblem = problem })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.admin_last_problems_close))
            }
        }
    )

    selectedProblem?.let { problem ->
        AlertDialog(
            onDismissRequest = { selectedProblem = null },
            title = {
                Text(
                    text = stringResource(R.string.admin_last_problems_dialog_title),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .fillMaxWidth()
                ) {
                    Text(
                        text = problem.toCopyableText(),
                        color = TextPrimary,
                        fontSize = 13.sp
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("Calma Crash Log", problem.toCopyableText())
                        clipboard?.setPrimaryClip(clip)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.admin_last_problems_copied),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                ) {
                    Text(stringResource(R.string.admin_last_problems_copy))
                }
            },
            dismissButton = {
                TextButton(onClick = { selectedProblem = null }) {
                    Text(stringResource(R.string.admin_last_problems_close))
                }
            }
        )
    }
}

/** T-214 (P-05): the translated label; [DiagnosticProblemEntry.reason] stays English for support. */
@Composable
private fun DiagnosticProblemEntry.label(): String = when {
    labelRes == 0 -> reason
    labelArg != null -> stringResource(labelRes, labelArg)
    else -> stringResource(labelRes)
}

@Composable
private fun ProblemRow(problem: DiagnosticProblemEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0x1AFFFFFF))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = problem.label(),
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = problem.formattedDate,
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                if (problem.versionCode > 0) {
                    Text(
                        text = stringResource(R.string.admin_last_problems_version, problem.versionCode),
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                }
            }
        }
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = stringResource(R.string.admin_last_problems_dialog_title),
            tint = WarningAmber,
            modifier = Modifier.size(20.dp)
        )
    }
}

private const val MAX_ENTRIES = 5
