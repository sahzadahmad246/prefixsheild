package dev.shahzad.prefixshield.incall

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.os.PowerManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import dev.shahzad.prefixshield.BlockRecorder
import dev.shahzad.prefixshield.BlockSettings
import dev.shahzad.prefixshield.BlockedCall
import dev.shahzad.prefixshield.CallDecision
import dev.shahzad.prefixshield.NumberMatcher

class PrefixInCallService : InCallService() {
    private val settings by lazy { BlockSettings(this) }
    private var wasRinging = false

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF && settings.silenceWhenScreenTurnsOff()) {
                onSilenceRinger()
            }
        }
    }
    private var receiverRegistered = false
    private var proximityLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent): android.os.IBinder? {
        val binder = super.onBind(intent)
        CallSession.bind(this)
        CallSession.onChanged = { refreshChrome() }
        if (!receiverRegistered) {
            registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
            receiverRegistered = true
        }
        return binder
    }

    override fun onUnbind(intent: Intent): Boolean {
        CallSession.onChanged = null
        CallSession.unbind(this)
        CallRingtone.stop()
        CallRingtone.resetSilence()
        wasRinging = false
        CallNotifier.cancel(this)
        if (receiverRegistered) {
            unregisterReceiver(screenOffReceiver)
            receiverRegistered = false
        }
        setProximity(false)
        return super.onUnbind(intent)
    }

    override fun onCallAdded(call: Call) {
        val details = call.details
        val raws = listOfNotNull(
            details?.handle?.toString(),
            details?.handle?.schemeSpecificPart
        )
        if (call.state == Call.STATE_RINGING && settings.isBlockingEnabled()) {
            val matched = CallDecision.shouldBlock(this, raws)
            if (matched != null) {
                BlockRecorder.record(
                    this,
                    BlockedCall(
                        number = NumberMatcher.displayNumber(raws),
                        matchedPrefix = matched,
                        atMillis = System.currentTimeMillis()
                    )
                )
                call.reject(false, null)
                return
            }
        }
        if (call.state == Call.STATE_RINGING) {
            CallRingtone.resetSilence()
        }
        CallSession.add(call)
        launchCallUi()
    }

    override fun onCallRemoved(call: Call) {
        CallSession.remove(call)
    }

    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        CallSession.publish()
    }

    override fun onSilenceRinger() {
        if (CallSession.ui.value.incoming) CallRingtone.silence()
    }

    private fun refreshChrome() {
        val model = CallSession.ui.value
        val ringing = model.incoming && model.state == Call.STATE_RINGING
        if (!ringing && wasRinging) CallRingtone.resetSilence()
        wasRinging = ringing
        setProximity(model.hasCall && model.audioRoute == CallAudioState.ROUTE_EARPIECE && !ringing)
        if (!model.hasCall) {
            CallRingtone.stop()
            CallRingtone.resetSilence()
            CallNotifier.cancel(this)
            return
        }
        CallNotifier.show(this, model)
        if (ringing && !CallRingtone.isSilenced()) {
            CallRingtone.start(this)
        } else {
            CallRingtone.stop()
        }
    }

    @Suppress("DEPRECATION")
    private fun setProximity(enabled: Boolean) {
        val lock = proximityLock ?: runCatching {
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "myPhone:proximity")
                .also { it.setReferenceCounted(false) }
        }.getOrNull()?.also { proximityLock = it } ?: return
        if (enabled) {
            if (!lock.isHeld) lock.acquire()
        } else if (lock.isHeld) {
            lock.release()
        }
    }

    private fun launchCallUi() {
        val model = CallSession.ui.value
        val ringing = model.incoming && model.state == Call.STATE_RINGING
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        if (ringing && !locked && !AppForeground.isVisible) {
            startActivity(
                Intent(this, IncomingBannerActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            )
        } else {
            openFullCall()
        }
    }

    private fun openFullCall() {
        startActivity(
            Intent(this, InCallActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            )
        )
    }
}
