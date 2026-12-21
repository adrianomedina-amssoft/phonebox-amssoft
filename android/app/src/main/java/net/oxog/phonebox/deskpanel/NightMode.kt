package net.oxog.phonebox.deskpanel

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import java.util.Calendar

private const val WAKE = "net.oxog.phonebox.NIGHT_WAKE"
private const val CONFIRM_MS = 30_000L
private fun Context.nightPrefs() = getSharedPreferences("night-mode", Context.MODE_PRIVATE)
private fun Context.admin() = ComponentName(this, NightAdmin::class.java)
@TargetApi(23)
private fun Context.policy() = requireNotNull(getSystemService(DevicePolicyManager::class.java))
@TargetApi(23)
private fun Context.alarms() = requireNotNull(getSystemService(AlarmManager::class.java))
@TargetApi(23)
private fun Context.keyguard() = requireNotNull(getSystemService(KeyguardManager::class.java))
@TargetApi(23)
private fun Context.power() = requireNotNull(getSystemService(PowerManager::class.java))
private fun Context.wakeIntent() = PendingIntent.getBroadcast(this, 0,
    Intent(this, NightAlarm::class.java).setAction(WAKE), PendingIntent.FLAG_IMMUTABLE)

internal fun nightSlot(hour: Int, minute: Int) = if (hour < 6) hour * 6 + minute / 10 else -1
private fun Calendar.slot() = nightSlot(get(Calendar.HOUR_OF_DAY), get(Calendar.MINUTE))

internal fun nextNightCheck(now: Calendar): Long {
    val next = (now.clone() as Calendar).apply {
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        if (slot() < 0) {
            add(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
        } else {
            add(Calendar.MINUTE, 10 - get(Calendar.MINUTE) % 10)
        }
    }
    return (next.timeInMillis - now.timeInMillis).coerceAtLeast(1)
}
@TargetApi(23)
private fun Context.armMorning(now: Calendar) {
    val morning = (now.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 6)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    alarms().setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, morning.timeInMillis, wakeIntent())
}

class NightAdmin : DeviceAdminReceiver()

class NightAlarm : BroadcastReceiver() {
    @SuppressLint("WakelockTimeout", "NewApi")
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (!BuildConfig.M7 || Build.VERSION.SDK_INT != 33) return
        val prefs = context.nightPrefs()
        if (!prefs.getBoolean("enabled", false) || !prefs.getBoolean("sleeping", false)) return
        val now = Calendar.getInstance()
        if (now.slot() >= 0) {
            if (context.alarms().canScheduleExactAlarms()) {
                try {
                    context.armMorning(now)
                } catch (error: SecurityException) {
                    Log.w("PhoneBox", "Could not reschedule the morning alarm", error)
                }
            }
            return
        }
        prefs.edit().remove("sleeping").apply()
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || context.keyguard().isDeviceSecure) return
        // A wakeup alarm wakes the CPU. On the M7 a short screen lock also wakes the display.
        try {
            context.power().newWakeLock(
                PowerManager.SCREEN_DIM_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "PhoneBox:night-wake"
            ).acquire(3_000)
        } catch (error: SecurityException) {
            Log.w("PhoneBox", "Could not wake the display", error)
        }
    }
}

@SuppressLint("NewApi") // The M7 integration invokes this controller only on API 33.
internal class NightMode(
    private val activity: MainActivity,
    private val clock: () -> Calendar = { Calendar.getInstance() },
) {
    private val prefs = activity.nightPrefs()
    private val handler = Handler(Looper.getMainLooper())
    private var active = false
    private var confirmedSlot = -1
    private var deadline = 0L
    private var prompt: AlertDialog? = null
    private var settingsDialog: AlertDialog? = null
    private val tick = Runnable { check() }

    private val clockAndScreen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_ON) {
                confirmedSlot = -1
                closePrompt()
            }
            check()
        }
    }

    fun resume() {
        if (active) return
        active = true
        activity.registerReceiver(clockAndScreen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }, Context.RECEIVER_NOT_EXPORTED)
        check()
    }

    fun pause() {
        if (!active) return
        active = false
        activity.unregisterReceiver(clockAndScreen)
        handler.removeCallbacks(tick)
        closePrompt()
        settingsDialog?.dismiss()
    }

    fun settings() {
        val enabled = prefs.getBoolean("enabled", false)
        settingsDialog = AlertDialog.Builder(activity).setTitle("Modo noturno")
            .setMessage(problem() ?: "Das 00h às 06h, confirme presença a cada 10 minutos.")
            .setPositiveButton(if (enabled) "Desativar" else if (problem() == null) "Ativar" else "Configurar") { _, _ ->
                if (enabled) {
                    prefs.edit().putBoolean("enabled", false).apply()
                    clearSleep()
                } else {
                    enable()
                }
            }.setNegativeButton("Fechar", null).create().apply {
                setOnDismissListener { handler.post(tick) }
                show()
            }
    }

    private fun isHomeApp() =
        activity.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true

    private fun problem(): String? = when {
        activity.keyguard().isDeviceSecure -> "Modo noturno indispon?vel com bloqueio seguro."
        !isHomeApp() -> "Selecione o PhoneBox M7 como tela inicial para voltar ao painel ?s 06h."
        !activity.policy().isAdminActive(activity.admin()) -> "Autorize o PhoneBox a apagar a tela e depois volte a este menu."
        !activity.alarms().canScheduleExactAlarms() -> "Autorize alarmes exatos e depois volte a este menu."
        else -> null
    }

    private fun enable() {
        val action = when {
            activity.keyguard().isDeviceSecure -> {
                message("Modo noturno indispon?vel com bloqueio seguro.")
                return
            }
            !isHomeApp() -> Intent(Settings.ACTION_HOME_SETTINGS)
            !activity.policy().isAdminActive(activity.admin()) -> Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, activity.admin())
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Permite ao PhoneBox apagar o display.")
            !activity.alarms().canScheduleExactAlarms() -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:${activity.packageName}"))
            else -> {
                prefs.edit().putBoolean("enabled", true).apply()
                confirmedSlot = -1
                return
            }
        }
        try {
            activity.startActivity(action)
        } catch (_: ActivityNotFoundException) {
            message("Abra as Configura??es do Android para concluir a ativa??o.")
        }
    }

    private fun clearSleep() {
        prefs.edit().remove("sleeping").apply()
        activity.alarms().cancel(activity.wakeIntent())
    }

    private fun closePrompt() {
        prompt?.dismiss()
        prompt = null
    }

    private fun message(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()

    private fun check() {
        handler.removeCallbacks(tick)
        if (!active || !prefs.getBoolean("enabled", false)) return
        if (!activity.power().isInteractive) {
            closePrompt()
            return
        }
        if (activity.keyguard().isKeyguardLocked) {
            closePrompt()
            handler.postDelayed(tick, 1_000)
            return
        }

        val now = clock()
        val slot = now.slot()
        val panelFocused = activity.hasWindowFocus()
        if (prefs.getBoolean("sleeping", false)) {
            // Resuming behind the keyguard or another window must leave the wake alarm armed.
            if (!panelFocused) {
                handler.postDelayed(tick, 1_000)
                return
            }
            clearSleep()
            confirmedSlot = -1
        }
        if (slot < 0 || slot == confirmedSlot) {
            closePrompt()
            if (slot < 0) confirmedSlot = -1
            handler.postDelayed(tick, nextNightCheck(now))
            return
        }
        if (prompt == null && (!panelFocused || settingsDialog?.isShowing == true)) {
            handler.postDelayed(tick, 1_000)
            return
        }
        val error = problem()
        if (error != null) {
            closePrompt()
            message(error)
            return
        }
        val dialog = prompt ?: showPrompt()
        val elapsed = SystemClock.elapsedRealtime()
        if (dialog.window?.decorView?.hasWindowFocus() != true) {
            deadline = elapsed + CONFIRM_MS
        }
        val left = deadline - elapsed
        if (left <= 0) {
            closePrompt()
            if (sleep(now)) return
            confirmedSlot = slot
            handler.postDelayed(tick, nextNightCheck(now))
        } else {
            dialog.setMessage("A tela apaga em ${(left + 999) / 1000} segundos.")
            handler.postDelayed(tick, left.coerceAtMost(1_000))
        }
    }

    private fun showPrompt(): AlertDialog {
        deadline = SystemClock.elapsedRealtime() + CONFIRM_MS
        return AlertDialog.Builder(activity).setTitle("Tem algu?m a??")
            .setMessage("A tela apaga em 30 segundos.")
            .setCancelable(false)
            .setPositiveButton("Continuar exibindo", null).show().apply {
                prompt = this
                getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    if (SystemClock.elapsedRealtime() < deadline) {
                        confirmedSlot = clock().slot()
                        closePrompt()
                    }
                    check()
                }
            }
    }

    private fun sleep(now: Calendar): Boolean = try {
        if (problem() != null) error("Missing night mode permission")
        activity.armMorning(now)
        check(prefs.edit().putBoolean("sleeping", true).commit())
        activity.policy().lockNow()
        handler.postDelayed({
            if (active && prefs.getBoolean("sleeping", false) &&
                activity.power().isInteractive
            ) {
                confirmedSlot = clock().slot()
                sleepFailed()
                check()
            }
        }, 1_500)
        true
    } catch (_: IllegalStateException) {
        sleepFailed()
    } catch (_: SecurityException) {
        sleepFailed()
    }

    private fun sleepFailed(): Boolean {
        clearSleep()
        message("Não foi possível programar a tela para acordar. O painel continuará ligado.")
        return false
    }
}
