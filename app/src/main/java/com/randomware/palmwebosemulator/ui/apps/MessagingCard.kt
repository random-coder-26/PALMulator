package com.randomware.palmwebosemulator.ui.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.SmsMessage
import com.randomware.palmwebosemulator.core.telephony.SmsStatus
import com.randomware.palmwebosemulator.core.telephony.TelephonyUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessagingCard(
    profile: WebOsProfile,
    telephony: TelephonyUiState,
    activeThreadNumber: String?,
    onSelectThread: (String?) -> Unit,
    onSendSms: (String, String) -> Unit,
    onRetrySms: (String) -> Unit,
    onCallNumber: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var composingNewThread by remember { mutableStateOf(false) }
    var newRecipient by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0F151C)),
    ) {
        if (activeThreadNumber != null) {
            SmsConversationView(
                profile = profile,
                threadNumber = activeThreadNumber,
                messages = telephony.smsMessages.filter { it.threadNumber == activeThreadNumber },
                hasService = telephony.radio.hasCellularVoice,
                onBack = { onSelectThread(null) },
                onSend = { body -> onSendSms(activeThreadNumber, body) },
                onRetry = onRetrySms,
                onCall = { onCallNumber(activeThreadNumber) },
            )
            return
        }

        // Thread list header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF19232E))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Synergy Messaging", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(
                    text = if (telephony.radio.hasCellularVoice) "SMS Ready • ${telephony.radio.carrierName}" else "Offline (SMS queued/failed)",
                    color = if (telephony.radio.hasCellularVoice) Color(0xFF6DD47E) else Color(0xFFFFB74D),
                    fontSize = 11.sp,
                )
            }
            IconButton(onClick = { composingNewThread = !composingNewThread }) {
                Icon(Icons.Default.AddComment, contentDescription = "New SMS", tint = profile.accentColor)
            }
        }

        if (composingNewThread) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF161F2A))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = newRecipient,
                    onValueChange = { newRecipient = it },
                    placeholder = { Text("Phone number (e.g. 555-0123)", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                )
                Text(
                    text = "Open",
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(profile.accentColor)
                        .clickable {
                            val target = newRecipient.trim()
                            if (target.isNotEmpty()) {
                                composingNewThread = false
                                newRecipient = ""
                                onSelectThread(target)
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                )
            }
        }

        val threads = remember(telephony.smsMessages) {
            telephony.smsMessages
                .groupBy { it.threadNumber }
                .values
                .mapNotNull { msgs -> msgs.maxByOrNull { it.timestampMs }?.let { latest -> latest to msgs.size } }
                .sortedByDescending { it.first.timestampMs }
        }

        val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(threads, key = { it.first.threadNumber }) { (latest, count) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF18222E))
                        .border(1.dp, Color(0xFF253242), RoundedCornerShape(12.dp))
                        .clickable { onSelectThread(latest.threadNumber) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(profile.accentColor.copy(alpha = 0.25f)),
                    ) {
                        Text(
                            text = latest.contactName.firstOrNull()?.uppercase() ?: "?",
                            color = profile.accentColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = latest.contactName,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = timeFmt.format(Date(latest.timestampMs)),
                                color = Color(0xFF8396A8),
                                fontSize = 11.sp,
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = latest.body,
                            color = Color(0xFFAAB8C5),
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${latest.threadNumber} • $count msgs",
                            color = Color(0xFF6B7F93),
                            fontSize = 10.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmsConversationView(
    profile: WebOsProfile,
    threadNumber: String,
    messages: List<SmsMessage>,
    hasService: Boolean,
    onBack: () -> Unit,
    onSend: (String) -> Unit,
    onRetry: (String) -> Unit,
    onCall: () -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val contactName = messages.lastOrNull()?.contactName ?: threadNumber
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF19232E))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(contactName, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(threadNumber, color = Color(0xFF8CA0B5), fontSize = 11.sp)
            }
            IconButton(onClick = onCall) {
                Icon(Icons.Default.Call, contentDescription = "Call Contact", tint = Color(0xFF4ADE80))
            }
        }

        if (!hasService) {
            Text(
                text = "Radio Offline — Outgoing SMS will fail until signal/service is restored",
                color = Color(0xFFFFB74D),
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF2C1F0E))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(messages, key = { it.id }) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isIncoming) Arrangement.Start else Arrangement.End,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 270.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                when {
                                    msg.isIncoming -> Color(0xFF202C3A)
                                    msg.status == SmsStatus.FAILED -> Color(0xFF5A2125)
                                    else -> profile.accentColor.copy(alpha = 0.85f)
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(msg.body, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp)
                        Spacer(Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = fmt.format(Date(msg.timestampMs)),
                                color = Color(0xFFD0DFEC),
                                fontSize = 10.sp,
                            )
                            if (!msg.isIncoming) {
                                Text(
                                    text = msg.status.name.lowercase().replaceFirstChar { it.uppercase() },
                                    color = if (msg.status == SmsStatus.FAILED) Color(0xFFFFB4AB) else Color(0xFFE3F2FD),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (msg.status == SmsStatus.FAILED) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Retry",
                                        tint = Color.White,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { onRetry(msg.id) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF151E28))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Type SMS message...", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                ),
            )
            IconButton(
                onClick = {
                    val trimmed = draft.trim()
                    if (trimmed.isNotEmpty()) {
                        onSend(trimmed)
                        draft = ""
                    }
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(profile.accentColor),
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}
