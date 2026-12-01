package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FacebookRangeItem
import com.example.ui.RangesUiState
import com.example.ui.theme.FbBlue

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FacebookRangesSheet(
    state: RangesUiState,
    smsLyticState: RangesUiState,
    cloud2009State: RangesUiState,
    activePanel: Int, // 0 = Arzen, 1 = SMS Lytic, 2 = Cloud 2009
    onSelectPanel: (Int) -> Unit,
    onRefreshArzen: () -> Unit,
    onRefreshSmsLytic: () -> Unit,
    onRefreshCloud2009: () -> Unit,
    onSelectArzenRange: (FacebookRangeItem) -> Unit,
    onSelectSmsLyticRange: (FacebookRangeItem) -> Unit,
    onSelectCloud2009Range: (FacebookRangeItem) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember { mutableStateOf("") }
    var hotOnly by remember { mutableStateOf(false) }

    val currentState = when (activePanel) {
        1 -> smsLyticState
        2 -> cloud2009State
        else -> state
    }

    LaunchedEffect(activePanel) {
        when (activePanel) {
            1 -> if (smsLyticState.ranges.isEmpty() && !smsLyticState.isLoading) onRefreshSmsLytic()
            2 -> if (cloud2009State.ranges.isEmpty() && !cloud2009State.isLoading) onRefreshCloud2009()
            else -> if (state.ranges.isEmpty() && !state.isLoading) onRefreshArzen()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0E1523),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFFF97316), Color(0xFFEF4444))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = "Facebook Ranges",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Facebook Number Ranges",
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Top OTP & High Traffic countries sorted first",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.5.sp
                        )
                    }
                }

                IconButton(
                    onClick = {
                        when (activePanel) {
                            1 -> onRefreshSmsLytic()
                            2 -> onRefreshCloud2009()
                            else -> onRefreshArzen()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("ranges_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Ranges",
                        tint = Color(0xFF38BDF8)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Source Selector Tabs (Source 1, Source 2, Source 3)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0 to "Source 1", 1 to "Source 2", 2 to "Source 3").forEach { (idx, label) ->
                    val selected = activePanel == idx
                    Surface(
                        onClick = { onSelectPanel(idx) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) FbBlue else Color(0xFF151E30),
                        border = BorderStroke(
                            1.dp,
                            if (selected) Color(0xFF38BDF8) else Color(0xFF23324D)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (selected) Color.White else Color(0xFF94A3B8),
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Search + Hot Traffic filter
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = Color(0xFF64748B),
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    placeholder = {
                        Text("Search country or range...", color = Color(0xFF64748B), fontSize = 12.sp)
                    },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF2AABEE),
                        unfocusedBorderColor = Color(0xFF23324D),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedContainerColor = Color(0xFF151E30),
                        unfocusedContainerColor = Color(0xFF151E30)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    onClick = { hotOnly = !hotOnly },
                    shape = RoundedCornerShape(12.dp),
                    color = if (hotOnly) Color(0xFF3B1E0E) else Color(0xFF151E30),
                    border = BorderStroke(
                        1.dp,
                        if (hotOnly) Color(0xFFF97316) else Color(0xFF23324D)
                    ),
                    modifier = Modifier.height(52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🔥 Hot",
                            color = if (hotOnly) Color(0xFFFB923C) else Color(0xFFCBD5E1),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (activePanel == 0 && currentState.isApiKeyMissing) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2A1C0B),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "ARZEN_SMS_API_KEY is missing. Please add your ArzenSms API key in the AI Studio Secrets panel and rebuild.",
                        color = Color(0xFFFDE68A),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else if (currentState.isLoading && currentState.ranges.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color(0xFF38BDF8))
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Loading active range traffic...",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                }
            } else if (!currentState.error.isNullOrBlank() && currentState.ranges.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF35141C),
                    border = BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = currentState.error ?: "Error",
                            color = Color(0xFFFCA5A5),
                            fontSize = 12.5.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = {
                                when (activePanel) {
                                    1 -> onRefreshSmsLytic()
                                    2 -> onRefreshCloud2009()
                                    else -> onRefreshArzen()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = FbBlue)
                        ) {
                            Text("Retry", color = Color.White)
                        }
                    }
                }
            } else {
                val filtered = currentState.ranges.filter { item ->
                    val matchHot = !hotOnly || item.isHot
                    val q = searchQuery.trim().lowercase()
                    val matchQuery = q.isEmpty() ||
                        item.country.lowercase().contains(q) ||
                        item.range.lowercase().contains(q) ||
                        item.prefix.contains(q)
                    matchHot && matchQuery
                }

                if (filtered.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF141C2B),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No ranges matched right now. Tap Refresh to check again.",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.5.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 350.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.range }) { item ->
                            val isSelected = currentState.selectedRange?.range == item.range
                            Surface(
                                onClick = {
                                    when (activePanel) {
                                        1 -> onSelectSmsLyticRange(item)
                                        2 -> onSelectCloud2009Range(item)
                                        else -> onSelectArzenRange(item)
                                    }
                                },
                                shape = RoundedCornerShape(15.dp),
                                color = when {
                                    isSelected -> Color(0xFF162A45)
                                    item.isHot -> Color(0xFF161E31)
                                    else -> Color(0xFF131A29)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        isSelected -> Color(0xFF2AABEE)
                                        item.isHot -> Color(0xFFF97316).copy(alpha = 0.65f)
                                        else -> Color(0xFF23324D)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("range_item_${item.range}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF0C1220)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(text = item.flagEmoji, fontSize = 21.sp)
                                        }

                                        Spacer(modifier = Modifier.width(10.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = item.country,
                                                    color = Color.White,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (item.isHot) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = Color(0xFFF97316).copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            text = "🔥 HIGH",
                                                            color = Color(0xFFFB923C),
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = item.range,
                                                    color = Color(0xFF38BDF8),
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(
                                                    text = "• ${item.count} hits",
                                                    color = Color(0xFF34D399),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Button(
                                        onClick = {
                                            when (activePanel) {
                                                1 -> onSelectSmsLyticRange(item)
                                                2 -> onSelectCloud2009Range(item)
                                                else -> onSelectArzenRange(item)
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = FbBlue),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Bolt,
                                            contentDescription = null,
                                            tint = Color(0xFFFACC15),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Auto",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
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
}
