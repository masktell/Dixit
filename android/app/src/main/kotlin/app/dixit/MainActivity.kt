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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.dixit.core.card.LinkState
import app.dixit.core.screen.ScreenState
import app.dixit.core.update.Release
import app.dixit.ui.ControlActions
import app.dixit.ui.ControlState
import app.dixit.ui.MouseActions
import app.dixit.ui.MouseScreen
import app.dixit.ui.DixitTheme
import app.dixit.ui.MainScreen
import app.dixit.ui.PermissionDialog
import app.dixit.ui.SettingsActions
import app.dixit.ui.SettingsScreen
import app.dixit.ui.SnippetActions
import app.dixit.ui.SnippetsScreen
import app.dixit.ui.StopButton
import kotlinx.coroutines.launch

private enum class Place { HOME, SETTINGS, MOUSE, SNIPPETS }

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

    /** Résultat du dernier import ou export de raccourcis. */
    private var snippetMessage by mutableStateOf<String?>(null)

    private val importSnippets = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) lifecycleScope.launch { snippetMessage = controller.snippets.import(contentResolver, uri) }
    }

    private val exportSnippets = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) lifecycleScope.launch { snippetMessage = controller.snippets.export(contentResolver, uri) }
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
            val settings by controller.store.settings.collectAsStateWithLifecycle()
            DixitTheme(settings.dark) {
                var place by rememberSaveable { mutableStateOf(Place.HOME) }
                val screen by controller.screen.collectAsStateWithLifecycle()
                val writing by controller.writing.collectAsStateWithLifecycle()
                val darkIcons = place != Place.HOME && !settings.dark
                SideEffect {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = darkIcons
                    bars.isAppearanceLightNavigationBars = darkIcons
                }
                if (place == Place.MOUSE) {
                    Controls(screen, writing, back = { place = Place.HOME })
                } else if (place == Place.SNIPPETS) {
                    Stoppable(writing) { Snippets(screen, back = { place = Place.HOME; snippetMessage = null }) }
                } else if (place == Place.SETTINGS) {
                    val link by controller.link.state.collectAsStateWithLifecycle()
                    val card by controller.cardSettings.collectAsStateWithLifecycle()
                    val modelPresent by controller.modelPresent.collectAsStateWithLifecycle()
                    Stoppable(writing) {
                        SettingsScreen(
                            settings, link, card, settingsActions, onBack = { place = Place.HOME; modelProblem = null },
                            modelPresent, modelProblem,
                        )
                    }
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
                        onSnippets = { place = Place.SNIPPETS },
                        writing = writing,
                        onStop = controller::stopWriting,
                    )
                }
                refused?.let { reason ->
                    PermissionDialog(reason, onSettings = { refused = null; openAndroidSettings() }, onClose = { refused = null })
                }
            }
        }
    }

    /** [content], avec le bouton d'arrêt par-dessus tant qu'un texte s'écrit. */
    @Composable
    private fun Stoppable(writing: Boolean, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
        content()
        if (writing) StopButton(controller::stopWriting, Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 16.dp))
    }

    /** Souris ou clavier de l'ordinateur. */
    @Composable
    private fun Controls(screen: ScreenState, writing: Boolean, back: () -> Unit) {
        val remote = controller.remote
        val controls by controller.link.controls.collectAsStateWithLifecycle()
        val modifiers by remote.modifiers.collectAsStateWithLifecycle()
        val notice by remote.notice.collectAsStateWithLifecycle()
        val card by controller.cardSettings.collectAsStateWithLifecycle()
        val settings by controller.store.settings.collectAsStateWithLifecycle()
        val state = ControlState(screen, controls, modifiers, notice, windows = card?.windows != false, writing = writing)
        val common = ControlActions(
            enter = remote::enter, leave = remote::leave, modifier = remote::modifier, shortcut = remote::shortcut,
            press = ::press, release = controller::release, stop = controller::stopWriting, back = back,
        )
        MouseScreen(
            state, settings.airMouse, controller.air.available, common,
            MouseActions(
                pad = remote::pad, strip = remote::strip, setAir = controller.store::setAirMouse,
                startAir = controller::startAir, stopAir = controller::stopAir, steer = controller::steer,
                type = remote::text, key = remote::key, refused = { remote.tell("Un ordinateur ne peut pas recevoir ce caractère") },
            ),
        )
    }

    /** Textes prêts à envoyer. */
    @Composable
    private fun Snippets(screen: ScreenState, back: () -> Unit) {
        val snippets by controller.snippets.snippets.collectAsStateWithLifecycle()
        val link by controller.link.state.collectAsStateWithLifecycle()
        val idle by controller.writerIdle.collectAsStateWithLifecycle()
        SnippetsScreen(
            snippets, link, writing = !idle || screen == ScreenState.Finishing, screen as? ScreenState.Problem, snippetMessage,
            SnippetActions(
                send = { snippetMessage = null; controller.send(it) },
                change = { old, new -> snippetMessage = null; controller.snippets.change(old, new) },
                import = { runCatching { importSnippets.launch(arrayOf("*/*")) } },
                export = { runCatching { exportSnippets.launch("raccourcis-dixit.txt") } },
                write = controller::write, discard = controller::discard, back = back,
            ),
        )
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
            setDark = controller.store::setDark,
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
