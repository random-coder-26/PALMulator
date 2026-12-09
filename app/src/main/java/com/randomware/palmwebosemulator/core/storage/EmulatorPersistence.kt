package com.randomware.palmwebosemulator.core.storage

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.randomware.palmwebosemulator.core.apps.CustomWebOsApp
import com.randomware.palmwebosemulator.core.boot.BootViewMode
import com.randomware.palmwebosemulator.core.power.ChargeSource
import com.randomware.palmwebosemulator.core.profile.WebOsProfile
import com.randomware.palmwebosemulator.core.telephony.CallLogEntry
import com.randomware.palmwebosemulator.core.telephony.RadioState
import com.randomware.palmwebosemulator.core.telephony.RadioTechnology
import com.randomware.palmwebosemulator.core.telephony.SmsMessage
import kotlinx.coroutines.flow.first
import org.json.JSONArray

private val Context.palmulatorDataStore by preferencesDataStore(name = "palmulator_state_v1")

data class PersistedEmulatorSnapshot(
    val profile: WebOsProfile = WebOsProfile.PALM_WEBOS_1_4_5,
    val bootViewMode: BootViewMode = BootViewMode.SPLIT,
    val batteryLevel: Float = 82f,
    val chargeSource: ChargeSource = ChargeSource.NONE,
    val screenBrightness: Float = 0.85f,
    val screenTimeoutSec: Int = 60,
    val exhibitionEnabled: Boolean = true,
    val radio: RadioState = RadioState(),
    val callLogs: List<CallLogEntry> = emptyList(),
    val smsMessages: List<SmsMessage> = emptyList(),
    val customApps: List<CustomWebOsApp> = CustomWebOsApp.defaultSampleApps(),
)

class EmulatorPersistence(private val context: Context) {

    suspend fun loadSnapshot(): PersistedEmulatorSnapshot {
        val prefs = context.palmulatorDataStore.data.first()
        val profile = WebOsProfile.fromId(prefs[KEY_PROFILE])
        val bootMode = runCatching {
            BootViewMode.valueOf(prefs[KEY_BOOT_VIEW_MODE] ?: BootViewMode.SPLIT.name)
        }.getOrDefault(BootViewMode.SPLIT)

        val chargeSource = runCatching {
            ChargeSource.valueOf(prefs[KEY_CHARGE_SOURCE] ?: ChargeSource.NONE.name)
        }.getOrDefault(ChargeSource.NONE)

        val radio = RadioState(
            carrierName = prefs[KEY_CARRIER] ?: profile.defaultCarrier,
            signalBars = prefs[KEY_SIGNAL_BARS] ?: 4,
            radioTech = RadioTechnology.fromName(prefs[KEY_RADIO_TECH] ?: profile.defaultRadioTech),
            mobileDataEnabled = prefs[KEY_MOBILE_DATA] ?: true,
            wifiEnabled = prefs[KEY_WIFI] ?: true,
            airplaneMode = prefs[KEY_AIRPLANE] ?: false,
            roaming = prefs[KEY_ROAMING] ?: false,
        )

        val callLogs = prefs[KEY_CALL_LOGS]?.let { parseCallLogs(it) } ?: emptyList()
        val smsMessages = prefs[KEY_SMS_MESSAGES]?.let { parseSmsMessages(it) } ?: emptyList()
        val customApps = prefs[KEY_CUSTOM_APPS]?.let {
            runCatching { CustomWebOsApp.listFromJson(it) }.getOrNull()
        }?.takeIf { it.isNotEmpty() } ?: CustomWebOsApp.defaultSampleApps()

        return PersistedEmulatorSnapshot(
            profile = profile,
            bootViewMode = bootMode,
            batteryLevel = prefs[KEY_BATTERY] ?: 82f,
            chargeSource = chargeSource,
            screenBrightness = prefs[KEY_BRIGHTNESS] ?: 0.85f,
            screenTimeoutSec = prefs[KEY_TIMEOUT_SEC] ?: 60,
            exhibitionEnabled = prefs[KEY_EXHIBITION] ?: true,
            radio = radio,
            callLogs = callLogs,
            smsMessages = smsMessages,
            customApps = customApps,
        )
    }

    suspend fun saveSnapshot(snapshot: PersistedEmulatorSnapshot) {
        context.palmulatorDataStore.edit { prefs ->
            prefs[KEY_PROFILE] = snapshot.profile.id
            prefs[KEY_BOOT_VIEW_MODE] = snapshot.bootViewMode.name
            prefs[KEY_BATTERY] = snapshot.batteryLevel
            prefs[KEY_CHARGE_SOURCE] = snapshot.chargeSource.name
            prefs[KEY_BRIGHTNESS] = snapshot.screenBrightness
            prefs[KEY_TIMEOUT_SEC] = snapshot.screenTimeoutSec
            prefs[KEY_EXHIBITION] = snapshot.exhibitionEnabled

            prefs[KEY_CARRIER] = snapshot.radio.carrierName
            prefs[KEY_SIGNAL_BARS] = snapshot.radio.signalBars
            prefs[KEY_RADIO_TECH] = snapshot.radio.radioTech.name
            prefs[KEY_MOBILE_DATA] = snapshot.radio.mobileDataEnabled
            prefs[KEY_WIFI] = snapshot.radio.wifiEnabled
            prefs[KEY_AIRPLANE] = snapshot.radio.airplaneMode
            prefs[KEY_ROAMING] = snapshot.radio.roaming

            prefs[KEY_CALL_LOGS] = encodeCallLogs(snapshot.callLogs)
            prefs[KEY_SMS_MESSAGES] = encodeSmsMessages(snapshot.smsMessages)
            prefs[KEY_CUSTOM_APPS] = CustomWebOsApp.listToJson(snapshot.customApps)
        }
    }

    suspend fun clearAll() {
        context.palmulatorDataStore.edit { it.clear() }
    }

    private fun encodeCallLogs(logs: List<CallLogEntry>): String {
        val arr = JSONArray()
        logs.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    private fun parseCallLogs(json: String): List<CallLogEntry> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                add(CallLogEntry.fromJson(arr.getJSONObject(i)))
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeSmsMessages(messages: List<SmsMessage>): String {
        val arr = JSONArray()
        messages.forEach { arr.put(it.toJson()) }
        return arr.toString()
    }

    private fun parseSmsMessages(json: String): List<SmsMessage> = runCatching {
        val arr = JSONArray(json)
        buildList {
            for (i in 0 until arr.length()) {
                add(SmsMessage.fromJson(arr.getJSONObject(i)))
            }
        }
    }.getOrDefault(emptyList())

    companion object {
        private val KEY_PROFILE = stringPreferencesKey("os_profile")
        private val KEY_BOOT_VIEW_MODE = stringPreferencesKey("boot_view_mode")
        private val KEY_BATTERY = floatPreferencesKey("battery_level")
        private val KEY_CHARGE_SOURCE = stringPreferencesKey("charge_source")
        private val KEY_BRIGHTNESS = floatPreferencesKey("screen_brightness")
        private val KEY_TIMEOUT_SEC = intPreferencesKey("screen_timeout_sec")
        private val KEY_EXHIBITION = booleanPreferencesKey("exhibition_enabled")

        private val KEY_CARRIER = stringPreferencesKey("radio_carrier")
        private val KEY_SIGNAL_BARS = intPreferencesKey("radio_signal_bars")
        private val KEY_RADIO_TECH = stringPreferencesKey("radio_tech")
        private val KEY_MOBILE_DATA = booleanPreferencesKey("radio_mobile_data")
        private val KEY_WIFI = booleanPreferencesKey("radio_wifi")
        private val KEY_AIRPLANE = booleanPreferencesKey("radio_airplane")
        private val KEY_ROAMING = booleanPreferencesKey("radio_roaming")

        private val KEY_CALL_LOGS = stringPreferencesKey("call_logs_json")
        private val KEY_SMS_MESSAGES = stringPreferencesKey("sms_messages_json")
        private val KEY_CUSTOM_APPS = stringPreferencesKey("custom_apps_json")
    }
}
