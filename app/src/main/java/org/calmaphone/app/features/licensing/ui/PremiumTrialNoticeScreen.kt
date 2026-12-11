package org.calmaphone.app.features.licensing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.calmaphone.app.core.di.LocalAppContainer
import org.calmaphone.app.R
import org.calmaphone.app.core.designsystem.Button3DStyle
import org.calmaphone.app.core.designsystem.Elevated3DButton
import org.calmaphone.app.core.licensing.TrialPolicy
import org.calmaphone.app.core.theme.AppBackground
import org.calmaphone.app.core.theme.AppSurface
import org.calmaphone.app.core.theme.SuccessGreen
import org.calmaphone.app.core.theme.TextPrimary
import org.calmaphone.app.core.theme.TextSecondary
import org.calmaphone.app.core.theme.TextSize
import org.calmaphone.app.core.theme.WarningAmber

/**
 * The one screen of the setup that talks about money (M-06).
 *
 * Shown once, during setup, so nobody discovers the trial by watching it run out. It names the
 * premium features from the catalog rather than from a list of its own, so marking a feature
 * Premium in `features_config.json` is enough for it to appear here.
 */
@Composable
fun PremiumTrialNoticeScreen(
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    trialDays: Int = TrialPolicy.DEFAULT_TRIAL_DAYS,
    premiumFeatureTitles: List<String>? = null
) {
    val container = LocalAppContainer.current
    val titles = premiumFeatureTitles ?: remember(container) {
        container.featureStateManager.catalog.features.values
            .filter { it.isPremium }
            .map { it.uxMetadata.title }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(WarningAmber.copy(alpha = 0.18f))
                    .border(1.5.dp, WarningAmber.copy(alpha = 0.5f), RoundedCornerShape(26.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.WorkspacePremium,
                    contentDescription = null,
                    tint = WarningAmber,
                    modifier = Modifier.size(52.dp)
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.premium_notice_title),
                color = TextPrimary,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black
            )

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.premium_notice_body, trialDays),
                color = TextPrimary,
                fontSize = TextSize.body,
                lineHeight = 26.sp
            )

            if (titles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(AppSurface)
                        .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.premium_includes_heading),
                        color = TextSecondary,
                        fontSize = TextSize.label,
                        fontWeight = FontWeight.Bold
                    )
                    titles.forEach { title ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = title,
                                color = TextPrimary,
                                fontSize = TextSize.label,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.premium_notice_how),
                color = TextSecondary,
                fontSize = TextSize.label,
                lineHeight = 24.sp
            )

            Spacer(modifier = Modifier.height(12.dp))
        }

        Elevated3DButton(
            onClick = onContinue,
            style = Button3DStyle.Primary,
            modifier = Modifier.fillMaxWidth(),
            height = 64.dp
        ) {
            Text(
                text = stringResource(R.string.premium_notice_continue),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}
