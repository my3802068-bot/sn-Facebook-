package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FbBlue

@Composable
fun EliteBottomControls(
    isDarkMode: Boolean,
    isDesktopMode: Boolean,
    isTwoXSpeed: Boolean,
    isAutoCreateActive: Boolean,
    customPasswordPreview: String,
    autoVirtualNameEnabled: Boolean,
    activePaneNumber: Int,
    totalPanes: Int,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleDesktopMode: (Boolean) -> Unit,
    onCopyUid: () -> Unit,
    onCopyCookies: () -> Unit,
    onToggleTwoXSpeed: (Boolean) -> Unit,
    onOpenAutoSetup: () -> Unit,
    onOneTapAutoCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF0A0F1A),
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0A0F1A))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                // Upper Row: Dark Mode (OFF/ON) & Desktop Site (OFF/ON)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { onToggleDarkMode(!isDarkMode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDarkMode) Color(0xFF17253D) else Color(0xFF141B29),
                        border = BorderStroke(
                            1.dp,
                            if (isDarkMode) Color(0xFF2AABEE) else Color(0xFF25324B)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("toggle_dark_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isDarkMode) Icons.Default.DarkMode else Icons.Default.LightMode,
                                contentDescription = "Dark Mode",
                                tint = if (isDarkMode) Color(0xFF38BDF8) else Color(0xFFFBBF24),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isDarkMode) "Dark: ON" else "Dark: OFF",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = { onToggleDesktopMode(!isDesktopMode) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDesktopMode) Color(0xFF17253D) else Color(0xFF141B29),
                        border = BorderStroke(
                            1.dp,
                            if (isDesktopMode) FbBlue else Color(0xFF25324B)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("toggle_desktop_site_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isDesktopMode) Icons.Default.DesktopWindows else Icons.Default.Smartphone,
                                contentDescription = "Desktop Site",
                                tint = if (isDesktopMode) Color(0xFF60A5FA) else Color(0xFF94A3B8),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isDesktopMode) "Desktop: ON" else "Desktop: OFF",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Middle Row: UID Copy, Cookies Copy, and 2x Speed
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onCopyUid,
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF152238),
                        border = BorderStroke(1.dp, FbBlue.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("uid_copy_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Badge,
                                contentDescription = "UID Copy",
                                tint = Color(0xFF60A5FA),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (totalPanes > 1) "UID #$activePaneNumber" else "UID Copy",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = onCopyCookies,
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF122629),
                        border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.75f)),
                        modifier = Modifier
                            .weight(1.1f)
                            .height(48.dp)
                            .testTag("cookies_copy_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cookie,
                                contentDescription = "Cookies Copy",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (totalPanes > 1) "Cookies #$activePaneNumber" else "Cookies",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = { onToggleTwoXSpeed(!isTwoXSpeed) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isTwoXSpeed) Color(0xFF2B210B) else Color(0xFF141B29),
                        border = BorderStroke(
                            1.dp,
                            if (isTwoXSpeed) Color(0xFFFACC15) else Color(0xFF25324B)
                        ),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(48.dp)
                            .testTag("speed_2x_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = "2x Speed",
                                tint = if (isTwoXSpeed) Color(0xFFFACC15) else Color(0xFF94A3B8),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = if (isTwoXSpeed) "2× ON" else "2×",
                                color = if (isTwoXSpeed) Color(0xFFFDE047) else Color(0xFFE2E8F0),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Auto Create Row: Custom Pass & Virtual Name Pill + 1-Tap Auto Create Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onOpenAutoSetup,
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF121A2C),
                        border = BorderStroke(1.dp, Color(0xFF273957)),
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("open_auto_setup_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = "Custom Pass and Virtual Name Setup",
                                tint = Color(0xFFFACC15),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pass: $customPasswordPreview",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (autoVirtualNameEnabled) "Auto Virtual Name: ON" else "Manual Virtual Name",
                                    color = Color(0xFF38BDF8),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onOneTapAutoCreate,
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Transparent,
                        border = BorderStroke(
                            1.dp,
                            if (isAutoCreateActive) Color(0xFF10B981) else Color(0xFF38BDF8)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .background(
                                brush = Brush.horizontalGradient(
                                    colors = if (isAutoCreateActive) {
                                        listOf(Color(0xFF047857), Color(0xFF10B981))
                                    } else {
                                        listOf(FbBlue, Color(0xFF0284C7))
                                    }
                                ),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .testTag("one_tap_auto_create_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = "Auto Create Facebook Account",
                                tint = Color(0xFFFACC15),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isAutoCreateActive) "Auto Active" else "Auto Create",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFF1A2438), thickness = 1.dp)
        }
    }
}
