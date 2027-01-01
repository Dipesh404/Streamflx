package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.StreamFlixAccent
import com.example.ui.theme.StreamFlixAccentSoft
import com.example.ui.theme.StreamFlixBorder
import com.example.ui.theme.StreamFlixDialogSurface
import com.example.ui.theme.StreamFlixTextPrimary
import com.example.ui.theme.StreamFlixTextSecondary

/**
 * Cinema-styled dark confirmation dialog shown when pressing Back on the home screen.
 */
@Composable
fun ExitConfirmationDialog(
  onStay: () -> Unit,
  onConfirmExit: () -> Unit,
) {
  Dialog(
    onDismissRequest = onStay,
    properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = StreamFlixDialogSurface,
      border = BorderStroke(1.dp, StreamFlixBorder),
      tonalElevation = 8.dp,
      modifier = Modifier.fillMaxWidth().testTag("exit_dialog"),
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
      ) {
        Box(
          modifier =
            Modifier.size(56.dp)
              .clip(CircleShape)
              .background(StreamFlixAccentSoft),
          contentAlignment = Alignment.Center,
        ) {
          Image(
            painter = painterResource(id = R.drawable.ic_exit_app),
            contentDescription = stringResource(id = R.string.exit_icon_description),
            modifier = Modifier.size(26.dp),
          )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
          text = stringResource(id = R.string.exit_dialog_title),
          color = StreamFlixTextPrimary,
          fontSize = 20.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
          text = stringResource(id = R.string.exit_dialog_message),
          color = StreamFlixTextSecondary,
          fontSize = 14.sp,
          lineHeight = 20.sp,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(24.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedButton(
            onClick = onStay,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, StreamFlixBorder),
            modifier = Modifier.weight(1f).height(48.dp).testTag("exit_stay_button"),
          ) {
            Text(
              text = stringResource(id = R.string.exit_dialog_stay),
              color = StreamFlixTextPrimary,
              fontSize = 14.sp,
              fontWeight = FontWeight.SemiBold,
            )
          }

          Button(
            onClick = onConfirmExit,
            shape = RoundedCornerShape(14.dp),
            colors =
              ButtonDefaults.buttonColors(
                containerColor = StreamFlixAccent,
                contentColor = StreamFlixTextPrimary,
              ),
            modifier = Modifier.weight(1f).height(48.dp).testTag("exit_confirm_button"),
          ) {
            Text(
              text = stringResource(id = R.string.exit_dialog_confirm),
              fontSize = 14.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}
