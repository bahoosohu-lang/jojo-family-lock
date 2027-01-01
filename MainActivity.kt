package com.jojo.familylock

import android.app.*
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.ActivityCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions

class AdminReceiver : DeviceAdminReceiver()

private const val CHANNEL_ID = "jojo_lock_channel"
private const val NOTIF_ID = 101

fun ensureFirebase(ctx: Context) {
    if (FirebaseApp.getApps(ctx).isEmpty()) {
        val options = FirebaseOptions.Builder()
            .setApiKey("AIzaSyDmH-voegPvr81tV-PZN8w4eVMEzOWlQ5Q")
            .setApplicationId("1:6320287225:web:5716f440f9bad75942e128")
            .setProjectId("jojo-6ef29")
            .setStorageBucket("jojo-6ef29.firebasestorage.app")
            .setGcmSenderId("6320287225")
            .build()
        FirebaseApp.initializeApp(ctx, options)
    }
}

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ensureFirebase(this)

        if (Build.VERSION.SDK_INT >= 33 &&
            ActivityCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40,40,40,40)
        }
        val title = TextView(this).apply {
            text = "Jojo Family Lock\nهي ايپ ابا امان جي اجازت سان لڳل آهي."
            textSize = 22f
        }
        val childId = EditText(this).apply { hint = "child1 يا child2 لکو" }
        val email = EditText(this).apply { hint = "Firebase Email" }
        val password = EditText(this).apply {
            hint = "Firebase Password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val adminBtn = Button(this).apply { text = "1. Device Admin اجازت ڏيو" }
        val startBtn = Button(this).apply { text = "2. Login ڪري شروع ڪريو" }
        val msg = TextView(this)

        layout.addView(title); layout.addView(childId)
        layout.addView(email); layout.addView(password)
        layout.addView(adminBtn); layout.addView(startBtn); layout.addView(msg)
        setContentView(layout)

        val prefs = getSharedPreferences("jojo", MODE_PRIVATE)
        val savedId = prefs.getString("childId", null)
        if (savedId != null && FirebaseAuth.getInstance().currentUser != null) {
            childId.setText(savedId)
            msg.text = "✅ اڳ ۾ ئي شروع ٿيل آهي: $savedId"
        }

        adminBtn.setOnClickListener {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                    ComponentName(this@MainActivity, AdminReceiver::class.java))
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "ابا امان پڙهائي جي وقت موبائيل لاڪ ڪري سگهن")
            }
            startActivity(intent)
        }

        startBtn.setOnClickListener {
            val id = childId.text.toString().trim()
            if(id.isEmpty()){ msg.text="child1 يا child2 لکو"; return@setOnClickListener }
            FirebaseAuth.getInstance()
                .signInWithEmailAndPassword(email.text.toString().trim(), password.text.toString())
                .addOnSuccessListener {
                    prefs.edit().putString("childId", id).putBoolean("enabled", true).apply()
                    startLockService(this)
                    msg.text = "✅ شروع ٿي ويو: $id"
                }
                .addOnFailureListener { msg.text = "Login نه ٿيو: ${it.message}" }
        }
    }
}

fun startLockService(ctx: Context) {
    val intent = Intent(ctx, LockService::class.java)
    if (Build.VERSION.SDK_INT >= 26) {
        ctx.startForegroundService(intent)
    } else {
        ctx.startService(intent)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val prefs = context.getSharedPreferences("jojo", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("enabled", false)
        if (enabled) {
            startLockService(context)
        }
    }
}

class LockService : Service() {
    override fun onBind(intent: Intent?) = null

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Jojo Family Lock",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Jojo Family Lock")
            .setContentText("محفوظ طريقي سان هلي رهيو آهي")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_ID, buildNotification(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else if (Build.VERSION.SDK_INT >= 26) {
            startForeground(NOTIF_ID, buildNotification())
        }

        ensureFirebase(this)
        val childId = getSharedPreferences("jojo", MODE_PRIVATE)
            .getString("childId", "child1") ?: "child1"

        FirebaseFirestore.getInstance()
            .collection("children").document(childId)
            .addSnapshotListener { snap, _ ->
                val locked = snap?.getBoolean("locked") == true
                if (locked) {
                    val dpm = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
                    val admin = ComponentName(this, AdminReceiver::class.java)
                    if (dpm.isAdminActive(admin)) dpm.lockNow()
                }
            }
        return START_STICKY
    }
}
