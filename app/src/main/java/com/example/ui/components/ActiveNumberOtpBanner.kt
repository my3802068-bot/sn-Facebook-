package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CountryFlagHelper
import com.example.ui.AutoCreateSessionState

@Composable
fun ActiveNumberOtpBanner(
    session: AutoCreateSessionState,
    onCopyNumber: (String) -> Unit,
    onCopyText: (label: String, value: String) -> Unit,
    onCopyAndPasteOtp: (String) -> Unit,
    onSwapNumber: () -> Unit,
    onCancelSession: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = session.isActive) {
        val numberObj = session.currentNumber
        val rangeItem = session.selectedRange
        val flag = rangeItem?.flagEmoji
            ?: CountryFlagHelper.flagFor(numberObj?.country, numberObj?.range)
        val hasOtp = session.otpCode.isNotBlank()
        val identity = session.virtualIdentity

        Surface(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0E1729),
            border = BorderStroke(
                1.dp,
                if (hasOtp) Color(0xFF10B981) else Color(0xFF2AABEE).copy(alpha = 0.6f)
            ),
            shadowElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Number & Flag on the left
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = numberObj != null) {
                                numberObj?.fullNumber?.let(onCopyNumber)
                            }
                            .padding(end = 6.dp)
                    ) {
                        Text(text = flag, fontSize = 20.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = numberObj?.fullNumber ?: (rangeItem?.range ?: "Allocating..."),
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("active_number_text")
                                )
                                if (numberObj != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy Number",
                                        tint = Color(0xFF64748B),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Text(
                                text = session.error ?: session.statusText,
                                color = when {
                                    session.error != null -> Color(0xFFF87171)
                                    hasOtp -> Color(0xFF34D399)
                                    else -> Color(0xFF94A3B8)
                                },
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // OTP Box right beside the number
                    Surface(
                        onClick = {
                            if (hasOtp) onCopyAndPasteOtp(session.otpCode)
                        },
                        enabled = hasOtp,
                        shape = RoundedCornerShape(10.dp),
                        color = if (hasOtp) Color(0xFF0E3A2B) else Color(0xFF152035),
                        border = BorderStroke(
                            1.dp,
                            if (hasOtp) Color(0xFF10B981) else Color(0xFF283A5A)
                        ),
                        modifier = Modifier
                            .height(38.dp)
                            .testTag("active_otp_box")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (session.isPollingOtp && !hasOtp) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(13.dp),
                                    color = Color(0xFF38BDF8),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "OTP...",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            } else if (hasOtp) {
                                Icon(
                                    imageVector = Icons.Default.Sms,
                                    contentDescription = "OTP Ready",
                                    tint = Color(0xFF34D399),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = session.otpCode,
                                    color = Color(0xFF34D399),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace
                                )
                            } else {
                                Text(
                                    text = "---",
                                    color = Color(0xFF64748B),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = onSwapNumber,
                        enabled = !session.isAllocating && !session.isSwapping,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("swap_number_button")
                    ) {
                        if (session.isSwapping || session.isAllocating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color(0xFFFBBF24),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Autorenew,
                                contentDescription = "Change Number",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onCancelSession,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("cancel_auto_create_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Stop Auto Create",
                            tint = Color(0xFF94A3B8),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Virtual Name + Custom Password Badges
                if (identity != null || session.passwordUsed.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (identity != null) {
                            Surface(
                                onClick = { onCopyText("Virtual Name", identity.fullName) },
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF132036),
                                border = BorderStroke(1.dp, Color(0xFF263B5E)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = "Copy Virtual Name",
                                        tint = Color(0xFF38BDF8),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = identity.fullName,
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (session.passwordUsed.isNotBlank()) {
                            Surface(
                                onClick = { onCopyText("Custom Password", session.passwordUsed) },
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF1F1D14),
                                border = BorderStroke(1.dp, Color(0xFFFACC15).copy(alpha = 0.45f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Key,
                                        contentDescription = "Copy Password",
                                        tint = Color(0xFFFACC15),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = session.passwordUsed,
                                        color = Color(0xFFFEF08A),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
