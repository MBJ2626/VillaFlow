package tn.villaflow.app.push

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.google.firebase.FirebaseApp
import tn.villaflow.app.MainActivity
import tn.villaflow.app.R
import tn.villaflow.app.data.operationRef
import tn.villaflow.app.data.productOf
import tn.villaflow.app.domain.NotificationSubject
import tn.villaflow.app.domain.NotificationType
import tn.villaflow.app.domain.prepOf
import tn.villaflow.app.domain.subjectOf
import tn.villaflow.app.ui.villaToday

/** Named in supabase/functions/push/fcm.ts too. */
private const val CHANNEL = "villa"

private const val NOTIFICATION_ID = "notification_id"
private const val TYPE = "type"
private const val ENTITY_TYPE = "entity_type"
private const val ENTITY_ID = "entity_id"

/** A notification the person tapped outside the app. */
data class TappedNotification(val id: String, val subject: NotificationSubject?)

fun createNotificationChannel(context: Context) {
    val channel =
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(context.getString(R.string.notifications_channel))
            .build()
    NotificationManagerCompat.from(context).createNotificationChannel(channel)
}

fun canNotify(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled()

/** Android shows the ones that arrive in the background. This is for those received on screen. */
@SuppressLint("MissingPermission")
fun show(context: Context, title: String, body: String, data: Map<String, String>) {
    val id = data[NOTIFICATION_ID] ?: return
    val allowed =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    if (!allowed) return
    val open =
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    data.forEach { (key, value) -> open.putExtra(key, value) }
    val tap =
        PendingIntent.getActivity(
            context,
            id.hashCode(),
            open,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    val notification =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_home)
            .setColor(ContextCompat.getColor(context, R.color.logo_wave))
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
    NotificationManagerCompat.from(context).notify(id, 0, notification)
}

/** Null when the app was opened another way, or again from the recent apps. */
fun Intent.tappedNotification(): TappedNotification? {
    if (flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    val id = getStringExtra(NOTIFICATION_ID) ?: return null
    val type = NotificationType.of(getStringExtra(TYPE))
    val operation = operationRef(getStringExtra(ENTITY_TYPE), getStringExtra(ENTITY_ID))
    val product = productOf(getStringExtra(ENTITY_TYPE), getStringExtra(ENTITY_ID))
    val prep = prepOf(getStringExtra(ENTITY_TYPE), getStringExtra(ENTITY_ID))
    return TappedNotification(id, subjectOf(type, operation, villaToday(), product, prep))
}

private const val PREFERENCES = "notifications"
private const val ASKED = "asked"

/** Android only shows its question to those who did not answer yet. The app asks it once by itself. */
@Composable
fun AskForNotificationsOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val useful = FirebaseApp.getApps(context).isNotEmpty() && !canNotify(context)
        if (useful && !preferences.getBoolean(ASKED, false)) {
            preferences.edit { putBoolean(ASKED, true) }
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

fun openNotificationSettings(context: Context) = context.startActivity(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
)
