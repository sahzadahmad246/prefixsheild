package dev.shahzad.prefixshield.incall

import android.os.Bundle
import android.telecom.Call
import android.telecom.CallAudioState
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Dialpad
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private val CallBg = Color(0xFF111728)
private val CallGray = Color(0xFF27334C)
private val CallRed = Color(0xFFB93143)
private val CallWhite = Color.White
private val CallDim = Color(0xFFB7C5DD)

class InCallActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setContent {
            val model by CallSession.ui.collectAsStateWithLifecycle()
            LaunchedEffect(model.hasCall) {
                if (!model.hasCall) finish()
            }
            InCallScreen(model)
        }
    }

    override fun onResume() {
        super.onResume()
        AppForeground.onResume()
    }

    override fun onPause() {
        AppForeground.onPause()
        super.onPause()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (CallSession.ui.value.incoming && isSilenceKey(keyCode)) {
            CallSession.service?.onSilenceRinger()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun isSilenceKey(keyCode: Int): Boolean = keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
        keyCode == KeyEvent.KEYCODE_VOLUME_MUTE ||
        keyCode == KeyEvent.KEYCODE_MUTE
}

@Composable
private fun InCallScreen(model: CallUiModel) {
    if (model.incoming) {
        IncomingCallScreen(model)
        return
    }
    var keypad by remember { mutableStateOf(false) }
    var audioMenu by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(model.state, model.connectedAt) {
        seconds = if (model.connectedAt > 0L) {
            ((System.currentTimeMillis() - model.connectedAt) / 1000L).toInt().coerceAtLeast(0)
        } else 0
        if (model.state == Call.STATE_ACTIVE) {
            while (true) {
                delay(1000)
                seconds++
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF22385F), CallBg)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(12.dp))
        Text(
            model.title,
            color = CallWhite,
            fontSize = 32.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                model.holding -> "On Hold"
                model.state == Call.STATE_ACTIVE -> formatElapsed(seconds)
                else -> model.status.ifBlank { "mobile" }
            },
            color = CallDim,
            fontSize = 17.sp
        )
        Spacer(Modifier.weight(1f))

        if (keypad) {
            InCallKeypad(onDigit = { CallSession.dtmf(it) })
            Spacer(Modifier.height(16.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CallAction(
                if (model.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                if (model.muted) "unmute" else "mute",
                model.muted
            ) { CallSession.setMuted(!model.muted) }
            CallAction(Icons.Filled.Dialpad, if (keypad) "hide" else "keypad", keypad) {
                keypad = !keypad
            }
            Box {
                val extraRoute = model.audioOptions.any {
                    it.route == CallAudioState.ROUTE_BLUETOOTH || it.route == CallAudioState.ROUTE_WIRED_HEADSET
                }
                CallAction(audioIcon(model.audioRoute), model.audioLabel.lowercase(), model.audioRoute != CallAudioState.ROUTE_EARPIECE) {
                    if (extraRoute) {
                        audioMenu = true
                    } else {
                        val next = if (model.audioRoute == CallAudioState.ROUTE_SPEAKER) {
                            CallAudioState.ROUTE_EARPIECE
                        } else {
                            CallAudioState.ROUTE_SPEAKER
                        }
                        CallSession.setAudioRoute(next)
                    }
                }
                if (extraRoute) {
                    DropdownMenu(
                        expanded = audioMenu,
                        onDismissRequest = { audioMenu = false },
                        containerColor = CallGray
                    ) {
                        model.audioOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label, color = CallWhite) },
                                onClick = {
                                    audioMenu = false
                                    CallSession.setAudioRoute(option.route)
                                },
                                leadingIcon = {
                                    Icon(audioIcon(option.route), contentDescription = null, tint = CallWhite)
                                }
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CallAction(
                if (model.holding) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                if (model.holding) "resume" else "hold",
                model.holding
            ) { CallSession.toggleHold() }
        }
        Spacer(Modifier.height(36.dp))

        CallControl(Icons.Filled.CallEnd, CallRed, "End") { CallSession.hangup() }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun IncomingCallScreen(model: CallUiModel) {
    var showReplies by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val reveal by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(260),
        label = "Caller reveal"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF142521))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Incoming call", color = Color(0xFFBCD5CE), fontSize = 15.sp)
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                alpha = reveal
                translationY = (1f - reveal) * 12.dp.toPx()
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color(0xFF2C4C43)),
                contentAlignment = Alignment.Center
            ) {
                val initial = model.name.trim().firstOrNull()
                if (initial == null) {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = CallWhite, modifier = Modifier.size(40.dp))
                } else {
                    Text(initial.uppercase(), color = CallWhite, fontSize = 37.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                model.title,
                color = CallWhite,
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (model.name.isNotBlank() && model.number.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(model.number, color = Color(0xFFBCD5CE), fontSize = 17.sp)
            }
        }
        Box {
            TextButton(onClick = { showReplies = true }) {
                Icon(Icons.Filled.Message, contentDescription = null, tint = CallWhite, modifier = Modifier.size(18.dp))
                Text("Reply with text", color = CallWhite, modifier = Modifier.padding(start = 8.dp))
            }
            DropdownMenu(expanded = showReplies, onDismissRequest = { showReplies = false }) {
                listOf("Can't talk now", "I'll call you later", "I'm busy").forEach { message ->
                    DropdownMenuItem(
                        text = { Text(message) },
                        onClick = {
                            showReplies = false
                            CallSession.rejectWithMessage(message)
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = CallSession::reject,
                modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF63363D)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
            ) {
                Text("Decline", color = CallWhite)
            }
            Button(
                onClick = CallSession::answer,
                modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA7E3CE)),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)
            ) {
                Text("Answer", color = Color(0xFF12382D))
            }
        }
    }
}

@Composable
private fun CallAction(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(CircleShape)
                .background(if (active) CallWhite else CallGray)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = if (active) CallBg else CallWhite, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = CallWhite, fontSize = 12.sp)
    }
}

@Composable
private fun CallControl(icon: ImageVector, color: Color, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(color)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = CallWhite, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = CallWhite, fontSize = 13.sp)
    }
}

@Composable
private fun InCallKeypad(onDigit: (Char) -> Unit) {
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
    keys.chunked(3).forEach { row ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.forEach { key ->
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(CallGray)
                        .clickable { onDigit(key.first()) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(key, color = CallWhite, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun audioIcon(route: Int): ImageVector = when (route) {
    CallAudioState.ROUTE_SPEAKER -> Icons.Filled.VolumeUp
    CallAudioState.ROUTE_BLUETOOTH -> Icons.Filled.Bluetooth
    CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Filled.Headset
    else -> Icons.Filled.PhoneInTalk
}

private fun formatElapsed(total: Int): String {
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
