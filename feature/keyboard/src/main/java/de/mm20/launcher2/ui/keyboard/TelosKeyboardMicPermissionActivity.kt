package de.mm20.launcher2.ui.keyboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import de.mm20.launcher2.i18n.R as I18nR

class TelosKeyboardMicPermissionActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            sendBroadcast(Intent(ACTION_MIC_PERMISSION_GRANTED).setPackage(packageName))
        } else {
            // Without feedback the mic key looks broken after a denial.
            android.widget.Toast.makeText(
                this, I18nR.string.kbui_mic_denied, android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            sendBroadcast(Intent(ACTION_MIC_PERMISSION_GRANTED).setPackage(packageName))
            finish()
        } else {
            requestPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    companion object {
        const val ACTION_MIC_PERMISSION_GRANTED = "de.mm20.launcher2.intent.action.MIC_PERMISSION_GRANTED"

        fun request(context: Context) {
            context.startActivity(
                Intent(context, TelosKeyboardMicPermissionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            )
        }
    }
}
