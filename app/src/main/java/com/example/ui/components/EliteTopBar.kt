package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Podcasts
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.FbBlue

@Composable
fun EliteTopBar(
    accountCount: Int,
    isAutoMode: Boolean,
    isTwoXSpeed: Boolean,
    isAdmin: Boolean,
    forcedAppLabel: String?,
    activeRangeLabel: String?,
    onClearAllData: () -> Unit,
    onOpenForceSheet: () -> Unit,
    onOpenRangesSheet: () -> Unit,
    onOpenLiveConsole: () -> Unit,
    onOpenHistorySheet: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onSelectAccountCount: (Int) -> Unit,
    onSetAutoMode: (Boolean) -> Unit,
    onReloadAll: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF0A0F1A),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand Identity: E lite
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF38BDF8), FbBlue)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "E",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = Color(0xFFFACC15),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "E lite",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 18.sp
                            )
                            if (isTwoXSpeed) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFFACC15).copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, Color(0xFFFACC15).copy(alpha = 0.7f))
                                ) {
                                    Text(
                                        text = "2×",
                                        color = Color(0xFFFDE047),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (isAdmin) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF10B981).copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = "ADMIN",
                                        color = Color(0xFF34D399),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        val statusText = buildString {
                            append(if (accountCount == 1) "1 Account" else "$accountCount Cloud")
                            if (accountCount > 1) {
                                append(if (isAutoMode) " • Auto ON" else " • Manual")
                            }
                            if (!activeRangeLabel.isNullOrBlank()) {
                                append(" • $activeRangeLabel")
                            } else if (!forcedAppLabel.isNullOrBlank()) {
                                append(" • $forcedAppLabel")
                            }
                        }

                        Text(
                            text = statusText,
                            color = when {
                                !activeRangeLabel.isNullOrBlank() -> Color(0xFFFB923C)
                                accountCount > 1 && isAutoMode -> Color(0xFF34D399)
                                !forcedAppLabel.isNullOrBlank() -> Color(0xFF38BDF8)
                                accountCount > 1 -> Color(0xFFFBBF24)
                                else -> Color(0xFF94A3B8)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 13.sp
                        )
                    }
                }

                // Top Bar Action Icons: Clear Data, Force App Selector, Admin Panel (if Admin), and 3-Dot Menu
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isAdmin) {
                        IconButton(
                            onClick = onOpenAdminPanel,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("top_admin_panel_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = "Admin Approval Panel",
                                tint = Color(0xFF34D399),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Clear Data Icon at Top of Home Page
                    IconButton(
                        onClick = onClearAllData,
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("top_clear_data_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear Data",
                            tint = Color(0xFFF87171),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // Force Icon (Select installed Facebook apps / Face Join)
                    IconButton(
                        onClick = onOpenForceSheet,
                        modifier = Modifier
                            .size(46.dp)
                            .testTag("top_force_app_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Apps,
                                contentDescription = "Force Facebook App",
                                tint = if (forcedAppLabel != null) Color(0xFF38BDF8) else Color(0xFFE2E8F0),
                                modifier = Modifier.size(22.dp)
                            )
                            if (forcedAppLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                            }
                        }
                    }

                    // 3-Dot Menu (1·2·3 Cloud, Auto Mode, FB Ranges, Live Console, History, Admin, Reload, Sign Out)
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(46.dp)
                                .testTag("three_dot_menu_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "More Options",
                                tint = Color.White
                            )
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                            containerColor = Color(0xFF111827),
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, Color(0xFF23324D)),
                            modifier = Modifier.widthIn(min = 265.dp, max = 300.dp)
                        ) {
                            // 1 · 2 · 3 Cloud (Accounts)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "1 · 2 · 3 Cloud (Accounts)",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Choose 1, 2 or 3 Facebook panes",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(1, 2, 3).forEach { count ->
                                        val selected = accountCount == count
                                        Surface(
                                            onClick = {
                                                onSelectAccountCount(count)
                                                menuExpanded = false
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (selected) FbBlue else Color(0xFF1B2538),
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) Color(0xFF38BDF8) else Color(0xFF2B3B58)
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp)
                                                .testTag("cloud_count_$count")
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = "$count",
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = Color(0xFF1F2D45))

                            // Auto Mode (OFF / ON)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Auto Mode",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = when {
                                        accountCount == 1 -> "Select 2 or 3 Cloud to enable Auto Mode"
                                        isAutoMode -> "ON: All panes act together automatically"
                                        else -> "OFF: Manual tap per pane"
                                    },
                                    color = Color(0xFF94A3B8),
                                    fontSize = 11.sp
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val isOff = !isAutoMode
                                    Surface(
                                        onClick = {
                                            onSetAutoMode(false)
                                            menuExpanded = false
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isOff) Color(0xFFF59E0B).copy(alpha = 0.22f) else Color(0xFF1B2538),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isOff) Color(0xFFF59E0B) else Color(0xFF2B3B58)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .testTag("menu_auto_off")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "OFF",
                                                color = if (isOff) Color(0xFFFBBF24) else Color(0xFFD1D5DB),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    val isOn = isAutoMode && accountCount > 1
                                    Surface(
                                        onClick = {
                                            if (accountCount == 1) {
                                                onSelectAccountCount(2)
                                            }
                                            onSetAutoMode(true)
                                            menuExpanded = false
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isOn) Color(0xFF10B981).copy(alpha = 0.22f) else Color(0xFF1B2538),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isOn) Color(0xFF10B981) else Color(0xFF2B3B58)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .testTag("menu_auto_on")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = "ON",
                                                color = if (isOn) Color(0xFF34D399) else Color(0xFFD1D5DB),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = Color(0xFF1F2D45))

                            // ArzenSms Upgrade Menu Items (FB Ranges, Live Console, History)
                            MenuActionRow(
                                icon = Icons.Default.LocalFireDepartment,
                                iconTint = Color(0xFFFB923C),
                                title = "FB Ranges (Auto Create)",
                                badgeText = "HOT",
                                badgeColor = Color(0xFFFB923C),
                                testTag = "menu_fb_ranges_button",
                                onClick = {
                                    menuExpanded = false
                                    onOpenRangesSheet()
                                }
                            )

                            MenuActionRow(
                                icon = Icons.Default.Podcasts,
                                iconTint = Color(0xFF34D399),
                                title = "Live Console (FB SMS)",
                                badgeText = "LIVE",
                                badgeColor = Color(0xFF34D399),
                                testTag = "menu_live_console_button",
                                onClick = {
                                    menuExpanded = false
                                    onOpenLiveConsole()
                                }
                            )

                            MenuActionRow(
                                icon = Icons.Default.History,
                                iconTint = Color(0xFF38BDF8),
                                title = "Number & OTP History",
                                testTag = "menu_sms_history_button",
                                onClick = {
                                    menuExpanded = false
                                    onOpenHistorySheet()
                                }
                            )

                            if (isAdmin) {
                                HorizontalDivider(color = Color(0xFF1F2D45))
                                MenuActionRow(
                                    icon = Icons.Default.AdminPanelSettings,
                                    iconTint = Color(0xFF34D399),
                                    title = "Admin Key Approvals",
                                    badgeText = "ADMIN",
                                    badgeColor = Color(0xFF34D399),
                                    testTag = "menu_admin_panel_button",
                                    onClick = {
                                        menuExpanded = false
                                        onOpenAdminPanel()
                                    }
                                )
                            }

                            HorizontalDivider(color = Color(0xFF1F2D45))

                            MenuActionRow(
                                icon = Icons.Default.Refresh,
                                iconTint = Color(0xFF38BDF8),
                                title = "Reload Facebook",
                                testTag = "menu_reload_button",
                                onClick = {
                                    menuExpanded = false
                                    onReloadAll()
                                }
                            )

                            MenuActionRow(
                                icon = Icons.AutoMirrored.Filled.Logout,
                                iconTint = Color(0xFF94A3B8),
                                title = "Sign Out",
                                testTag = "menu_sign_out_button",
                                onClick = {
                                    menuExpanded = false
                                    onSignOut()
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFF1A2438), thickness = 1.dp)
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    badgeText: String? = null,
    badgeColor: Color = Color(0xFF38BDF8),
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!badgeText.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = badgeColor.copy(alpha = 0.18f)
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
