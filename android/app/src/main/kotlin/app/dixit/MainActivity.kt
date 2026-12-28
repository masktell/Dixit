package app.dixit

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.dixit.core.card.LinkState
import app.dixit.core.screen.ScreenState
import app.dixit.core.update.Release
import app.dixit.ui.ControlActions
import app.dixit.ui.ControlState
import app.dixit.ui.KeyboardActions
import app.dixit.ui.KeyboardScreen
import app.dixit.ui.MouseActions
import app.dixit.ui.MouseScreen
import app.dixit.ui.DixitTheme
import app.dixit.ui.MainScreen
import app.dixit.ui.PermissionDialog
import app.dixit.ui.SettingsActions
import app.dixit.ui.SettingsScreen
import kotlinx.coroutines.launch

private enum class Place { HOME, SETTINGS, MOUSE, KEYBOARD }

class MainActivity : ComponentActivity() {
    private val controller get() = (application as DixitApplication).controller

    /** Autorisation refusée définitivement : ce qu'elle permettrait. */
    private var refused by mutableStateOf<String?>(null)
    private var afterBluetooth: () -> Unit = {}

    private val askMicrophone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
            refused = "Dixit a besoin du micro pour écouter ta dictée."
        }
    }

    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { answers ->
        if (answers.isNotEmpty() && answers.values.all { it }) withBluetooth(afterBluetooth)
        else if (!shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_SCAN)) {
            refused = "Dixit a besoin des appareils à proximité pour joindre la carte."
        }
    }

    private val enableBluetooth = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { answer ->
        if (answer.resultCode == RESULT_OK) afterBluetooth()
    }

    /** Raison du refus du dernier fichier choisi comme modèle local. */
    private var modelProblem by mutableStateOf<String?>(null)

    private val pickModel = registerForActivityResult(OpenLocalFile()) { uri ->
        if (uri != null) lifecycleScope.launch { modelProblem = controller.chooseModel(uri) }
    }

    /** Sélecteur limité aux fichiers présents sur le téléphone. */
    private class OpenLocalFile : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>) =
            super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DixitTheme {
                var place by rememberSaveable { mutableStateOf(Place.HOME) }
                val screen by controller.screen.collectAsStateWithLifecycle()
                val darkIcons = place != Place.HOME && !isSystemInDarkTheme()
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = darkIcons
                    bars.isAppearanceLightNavigationBars = darkIcons
                }
                if (place == Place.MOUSE || place == Place.KEYBOARD) {
                    Controls(screen, place, go = { place = it })
                } else if (place == Place.SETTINGS) {
                    val settings by controller.store.settings.collectAsStateWithLifecycle()
                    val link by controller.link.state.collectAsStateWithLifecycle()
                    val card by controller.cardSettings.collectAsStateWithLifecycle()
                    val modelPresent by controller.modelPresent.collectAsStateWithLifecycle()
                    SettingsScreen(
                        settings, link, card, settingsActions, onBack = { place = Place.HOME; modelProblem = null },
                        modelPresent, modelProblem,
                    )
                } else {
                    val link by controller.link.state.collectAsStateWithLifecycle()
                    val newVersion by controller.update.version.collectAsStateWithLifecycle()
                    MainScreen(
                        screen,
                        onPress = ::press,
                        onRelease = controller::release,
                        onEnter = controller::enter,
                        onWrite = controller::write,
                        onDiscard = controller::discard,
                        onSettings = { place = Place.SETTINGS },
                        onBluetooth = { withBluetooth(controller.link::start) },
                        newVersion = newVersion,
                        onDownload = ::downloadUpdate,
                        cardConnected = link == LinkState.CONNECTED,
                        onMouse = { place = Place.MOUSE },
                        onKeyboard = { place = Place.KEYBOARD },
                    )
                }
                refused?.let { reason ->
                    PermissionDialog(reason, onSettings = { refused = null; openAndroidSettings() }, onClose = { refused = null })
                }
            }
        }
    }

    /** Souris ou clavier de l'ordinateur. */
    @Composable
    private fun Controls(screen: ScreenState, place: Place, go: (Place) -> Unit) {
        val remote = controller.remote
        val controls by controller.link.controls.collectAsStateWithLifecycle()
        val modifiers by remote.modifiers.collectAsStateWithLifecycle()
        val notice by remote.notice.collectAsStateWithLifecycle()
        val card by controller.cardSettings.collectAsStateWithLifecycle()
        val settings by controller.store.settings.collectAsStateWithLifecycle()
        val state = ControlState(screen, controls, modifiers, notice, windows = card?.windows != false)
        val common = ControlActions(
            enter = remote::enter, leave = remote::leave, modifier = remote::modifier, shortcut = remote::shortcut,
            press = ::press, release = controller::release, back = { go(Place.HOME) },
        )
        if (place == Place.KEYBOARD) {
            KeyboardScreen(state, common, KeyboardActions(remote::text, remote::key) { remote.tell("Un ordinateur ne peut pas recevoir ce caractère") })
        } else {
            MouseScreen(
                state, settings.airMouse, controller.air.available, common,
                MouseActions(
                    pad = remote::pad, button = remote::button, strip = remote::strip, setAir = controller.store::setAirMouse,
                    keyboard = { go(Place.KEYBOARD) }, startAir = controller::startAir, stopAir = controller::stopAir, steer = controller::steer,
                ),
            )
        }
    }

    private val settingsActions by lazy {
        SettingsActions(
            saveKey = controller::saveKey,
            deleteKey = { controller.store.setApiKey(null) },
            setMode = controller::setMode,
            chooseModel = { modelProblem = null; runCatching { pickModel.launch(arrayOf("*/*")) } },
            forgetModel = controller::forgetModel,
            setModel = controller.store::setModel,
            setFrench = controller.store::setFrench,
            setFeel = controller.store::setFeel,
            setClean = controller.store::setClean,
            pair = controller.link::pair,
            forgetCard = controller.link::forget,
            changeCard = controller::changeCard,
            typeTestPhrase = controller::typeTestPhrase,
            confirmKeyboard = controller.store::setKeyboardChecked,
            withBluetooth = ::withBluetooth,
        )
    }

    /** Faux si la dictée ne peut pas commencer : l'autorisation est alors demandée. */
    private fun press(): Boolean {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askMicrophone.launch(Manifest.permission.RECORD_AUDIO)
            return false
        }
        controller.press()
        return true
    }

    /** Demande ce qui manque, autorisation puis activation du Bluetooth, avant [action]. */
    private fun withBluetooth(action: () -> Unit) {
        afterBluetooth = action
        when {
            !controller.link.hasPermission() ->
                askBluetooth.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
            !controller.link.bluetoothOn() -> enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            else -> action()
        }
    }

    private fun openAndroidSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    /** Sans navigateur, rien ne s'ouvre. */
    private fun downloadUpdate() {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Release.APK_ADDRESS))) }
    }

    override fun onStart() {
        super.onStart()
        controller.shown()
    }

    override fun onStop() {
        controller.hidden()
        super.onStop()
    }
}
