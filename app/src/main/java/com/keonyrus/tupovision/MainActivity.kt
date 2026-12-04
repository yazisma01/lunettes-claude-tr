package com.keonyrus.tupovision

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val Accent = Color(0xFFD97757)
private val Warning = Color(0xFFFFB454)

class MainActivity : ComponentActivity() {

  private val androidPermissions =
      registerForActivityResult(RequestMultiplePermissions()) { Engine.refreshEnvironment() }

  // Camera access on the glasses is granted in the Meta AI app, which this launcher opens.
  // Kept outside this screen: Android may recreate it while Meta AI is in front, and the answer
  // must still reach the request that is waiting for it.
  companion object {
    private val permissionMutex = Mutex()
    private var permissionContinuation: CancellableContinuation<PermissionStatus>? = null
  }

  private val wearablesPermission =
      registerForActivityResult(Wearables.RequestPermissionContract()) { result ->
        val status = result.getOrDefault(PermissionStatus.Denied)
        permissionContinuation?.resume(status)
        permissionContinuation = null
      }

  private suspend fun requestWearablesPermission(permission: Permission): PermissionStatus =
      permissionMutex.withLock {
        suspendCancellableCoroutine { continuation ->
          permissionContinuation = continuation
          continuation.invokeOnCancellation { permissionContinuation = null }
          wearablesPermission.launch(permission)
        }
      }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val state by Engine.state.collectAsStateWithLifecycle()
      MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Color.Black)) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
          Screen(
              state = state,
              onGrantPermissions = ::requestAndroidPermissions,
              onInstallMetaAi = ::openMetaAiInStore,
              onRegister = { Engine.register(this) },
              onUnregister = { Engine.unregister(this) },
              onStart = { Engine.start(::requestWearablesPermission) },
              onCopyLog = ::copyLog,
              onShareLog = ::shareLog,
              onNotificationAccess = ::openNotificationAccess,
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    Engine.refreshEnvironment()
    Engine.rearmStandby()
    Engine.checkForUpdate(manual = false)
    Engine.loadVoices()
  }

  private fun requestAndroidPermissions() {
    val wanted = ArrayList<String>()
    wanted.addAll(Engine.REQUIRED_PERMISSIONS)
    // Optional: lets Claude put spoken reminders into the phone's calendar.
    wanted.addAll(Reminders.PERMISSIONS)
    // Optional: notes record where they were taken; without it they are saved without a place.
    wanted.addAll(Places.PERMISSIONS)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      wanted.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    androidPermissions.launch(wanted.toTypedArray())
  }

  private fun openMetaAiInStore() {
    val page = "details?id=com.facebook.stella"
    try {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://$page")))
    } catch (e: Exception) {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/$page")))
    }
  }

  private fun openNotificationAccess() {
    runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
  }

  private fun copyLog() {
    val clipboard = getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(
        ClipData.newPlainText("Gözlük Claude günlüğü", Engine.journalForSharing()),
    )
  }

  private fun shareLog() {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Gözlük Claude günlüğü")
            .putExtra(Intent.EXTRA_TEXT, Engine.journalForSharing())
    startActivity(Intent.createChooser(send, "Günlüğü gönder"))
  }
}

@Composable
private fun Screen(
    state: UiState,
    onGrantPermissions: () -> Unit,
    onInstallMetaAi: () -> Unit,
    onRegister: () -> Unit,
    onUnregister: () -> Unit,
    onStart: () -> Unit,
    onCopyLog: () -> Unit,
    onShareLog: () -> Unit,
    onNotificationAccess: () -> Unit,
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .safeDrawingPadding()
              .verticalScroll(rememberScrollState())
              .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text("Gözlük Claude", style = MaterialTheme.typography.headlineSmall)
    Text("Sürüm ${state.version}", style = MaterialTheme.typography.bodySmall)

    val error = state.error
    if (error != null) {
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(error, color = Warning)
          TextButton(onClick = { Engine.clearError() }) { Text("Tamam") }
        }
      }
    }

    UpdateSection(state)
    ConversationSection(state, onStart)
    DiagnosticSection(state)
    GlassesSection(state, onGrantPermissions, onInstallMetaAi, onRegister, onUnregister)
    ClaudeSection(state)
    LiveSection(state)
    StandbySection(state, onNotificationAccess)
    NotesSection(state)
    SettingsSection(state)
    LogSection(state, onCopyLog, onShareLog)
  }
}

@Composable
private fun UpdateSection(state: UiState) {
  val context = androidx.compose.ui.platform.LocalContext.current
  if (state.updateBuild > 0) {
    Card(modifier = Modifier.fillMaxWidth()) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(state.updateText, color = Accent, style = MaterialTheme.typography.titleMedium)
        Button(
            onClick = { Engine.installUpdate(context) },
            enabled = !state.updating,
            modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Güncelle")
        }
        Text(
            "Anahtarın, ayarların ve kamera erişimin korunur.",
            style = MaterialTheme.typography.bodySmall,
        )
      }
    }
  } else {
    Row(verticalAlignment = Alignment.CenterVertically) {
      TextButton(onClick = { Engine.checkForUpdate(manual = true) }) {
        Text("Güncelleme ara")
      }
      if (state.updateText.isNotEmpty()) {
        Text(state.updateText, style = MaterialTheme.typography.bodySmall)
      }
    }
  }
}

@Composable
private fun DiagnosticSection(state: UiState) {
  Section("Tanılama") {
    OutlinedButton(
        onClick = { Engine.testClaude() },
        enabled = state.signedIn && !state.testing,
    ) {
      Text("Claude'u test et")
    }
    Text(
        "Gözlük olmadan bir test sorusu gönderir ve yanıtı sesli okur: anahtarı, Anthropic " +
            "limitini ve sesi kontrol eder.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (state.testResult.isNotEmpty()) {
      Text(state.testResult, color = if (state.testResult.startsWith("Test başarılı")) Accent else Warning)
    }
  }
}

@Composable
private fun ConversationSection(state: UiState, onStart: () -> Unit) {
  val ready = state.signedIn && state.registered && state.permissionsGranted
  Section("Konuşma") {
    Button(
        onClick = { if (state.running) Engine.stop() else onStart() },
        enabled = state.running || ready,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
      Text(if (state.running) "Durdur" else "Konuşmayı başlat")
    }
    if (!ready && !state.running) {
      Text(
          "Önce aşağıdaki adımları tamamla: izinler, gözlüğün bağlanması ve Claude API " +
              "anahtarı.",
          style = MaterialTheme.typography.bodySmall,
      )
    }
    Text(state.phase.label, style = MaterialTheme.typography.titleMedium, color = Accent)
    if (state.wakeWord.isNotBlank()) {
      Text(
          "Uyandırma sözcüğü etkin: “${state.wakeWord.trim()}”, yalnızca ilk soru için " +
              "gerekli. Artık gerekmemesi için Ayarlar'daki alanı boşalt.",
          style = MaterialTheme.typography.bodySmall,
          color = Warning,
      )
    }
    if (state.partial.isNotEmpty()) Text("… ${state.partial}")
    if (state.question.isNotEmpty()) Text("Sen: ${state.question}")
    if (state.answer.isNotEmpty()) Text("Claude: ${state.answer}")
    val latency = state.latencyMs
    if (latency != null) {
      Text(
          "Yanıt öncesi gecikme: %.1f sn".format(latency / 1000.0),
          style = MaterialTheme.typography.bodySmall,
      )
    }
    val frame = state.frame
    if (frame != null) {
      Text("Claude'un baktığı:", style = MaterialTheme.typography.bodySmall)
      Image(
          bitmap = frame.asImageBitmap(),
          contentDescription = "Gözlük kamerasından görüntü",
          modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
          contentScale = ContentScale.Fit,
      )
    }
    if (state.running) {
      Text(
          "Oturum: ${state.sessionState} · akış: ${state.streamState} · " +
              "görüntü: ${state.frameInfo}",
          style = MaterialTheme.typography.bodySmall,
      )
      Text(
          "Gözlük sapına bir dokunuş duraklatır, ikincisi devam ettirir.",
          style = MaterialTheme.typography.bodySmall,
      )
    }
  }
}

@Composable
private fun GlassesSection(
    state: UiState,
    onGrantPermissions: () -> Unit,
    onInstallMetaAi: () -> Unit,
    onRegister: () -> Unit,
    onUnregister: () -> Unit,
) {
  Section("1. Gözlük") {
    StatusLine(state.permissionsGranted, "İzinler: Bluetooth ve mikrofon")
    if (!state.permissionsGranted) {
      OutlinedButton(onClick = onGrantPermissions) { Text("İzinleri ver") }
    }
    StatusLine(state.metaInstalled, "Meta AI uygulaması yüklü")
    if (!state.metaInstalled) {
      OutlinedButton(onClick = onInstallMetaAi) { Text("Meta AI'yi Google Play'de aç") }
    }
    Text(
        "Önce gözlük takılı ve bağlıyken Meta AI'de geliştirici modunu aç: Ayarlar → " +
            "Uygulama bilgisi, sürüm numarasına beş kez dokun, geliştirici modunu aç, ardından " +
            "Etkinleştir. Aynı ekranda, yüklü değilse Device Access Toolkit'in yanındaki Yükle'ye " +
            "dokun. Meta AI bağlantı açılırken hata gösterirse geliştirici modu kapanmıştır: " +
            "kapatıp yeniden aç, Meta AI'yi yeniden başlat ve bağlamayı baştan yap.",
        style = MaterialTheme.typography.bodySmall,
    )
    StatusLine(state.registered, "Uygulama gözlüğe bağlı (${state.registration})")
    if (state.registered) {
      StatusLine(state.hasActiveDevice, "Gözlük bağlı (cihaz sayısı: ${state.deviceCount})")
      TextButton(onClick = onUnregister) { Text("Bağlantıyı kaldır") }
    } else {
      OutlinedButton(onClick = onRegister, enabled = state.permissionsGranted) {
        Text("Gözlüğü Meta AI üzerinden bağla")
      }
    }
  }
}

@Composable
private fun ClaudeSection(state: UiState) {
  Section("2. Claude") {
    StatusLine(state.signedIn, "Claude API anahtarı bu telefonda kayıtlı")
    if (state.signedIn) {
      TextButton(onClick = { Engine.clearClaudeKey() }) { Text("Anahtarı sil") }
    } else {
      var draft by remember { mutableStateOf("") }
      OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          label = { Text("console.anthropic.com anahtarı (sk-ant-…)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          // A password field keeps the key out of keyboard suggestions and learning.
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          modifier = Modifier.fillMaxWidth(),
      )
      Button(
          onClick = {
            Engine.setClaudeKey(draft)
            draft = ""
          },
          enabled = draft.isNotBlank(),
      ) {
        Text("Anahtarı kaydet")
      }
      Text(
          "Anahtar bu telefonda şifreli saklanır ve yalnızca api.anthropic.com'a gönderilir. " +
              "Anthropic konsolunda aylık bir harcama limiti de belirle: sürprizlere karşı " +
              "tek gerçek güvence budur.",
          style = MaterialTheme.typography.bodySmall,
      )
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
      OutlinedButton(onClick = { expanded = true }, enabled = !state.running) {
        Text("Model: ${state.model}")
      }
      DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        state.models.forEach { id ->
          DropdownMenuItem(
              text = { Text(id) },
              onClick = {
                Engine.setModel(id)
                expanded = false
              },
          )
        }
      }
    }
    Text(
        "Haiku: hızlı ve en ucuz, günlük kullanım için yeterli. Sonnet: daha keskin, " +
            "yaklaşık üç kat pahalı. Opus: en iyisi, belirgin şekilde daha pahalı.",
        style = MaterialTheme.typography.bodySmall,
    )
    val budgetText = if (state.monthlyBudget > 0) " / ${state.monthlyBudget} \$" else ""
    Text(
        "Bu ay: %.2f \$".format(state.monthCost) + budgetText +
            " · ${state.monthQuestions} soru",
    )
    Text(
        "${state.monthInputTokens} token gönderildi · ${state.monthOutputTokens} alındı. " +
            "Uygulamanın Anthropic fiyatlarına göre hesapladığı tahmindir.",
        style = MaterialTheme.typography.bodySmall,
    )
    NumberField(
        value = state.monthlyBudget,
        label = "Dolar cinsinden aylık bütçe (0 = sınırsız)",
        onChange = { Engine.setMonthlyBudget(it) },
    )
  }
}

@Composable
private fun LiveSection(state: UiState) {
  Section("Gerçek zamanlı mod (Gemini Live)") {
    Text(
        "Kesintisiz konuşma: Gemini seni canlı duyar ve seninle konuşur, kamera videosunu " +
            "sürekli izler ve sözü kesilebilir. Yemek yapmak gibi bir işte yol göstermek için " +
            "ideal. Açık olduğu sürece Claude'un yerini alır.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (state.geminiKeySet) {
      SettingSwitch(
          title = "Gemini Live kullan",
          subtitle = "Kapalı: Claude'a geri dönülür.",
          checked = state.liveMode,
          enabled = !state.running,
          onChange = { Engine.setLiveMode(it) },
      )
      var expanded by remember { mutableStateOf(false) }
      Box {
        OutlinedButton(onClick = { expanded = true }, enabled = !state.running) {
          Text("Model: ${state.liveModel}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
          LIVE_MODELS.forEach { id ->
            DropdownMenuItem(
                text = { Text(id) },
                onClick = {
                  Engine.setLiveModel(id)
                  expanded = false
                },
            )
          }
        }
      }
      var visionOpen by remember { mutableStateOf(false) }
      val visions =
          listOf(
              0 to "Görüntü kapalı (yalnızca ses)",
              1 to "Sürekli görüntü (en çok tüketen)",
              3 to "3 sn'de bir kare",
              7 to "7 sn'de bir kare",
              15 to "15 sn'de bir kare",
          )
      Box {
        OutlinedButton(onClick = { visionOpen = true }, enabled = !state.running) {
          Text(visions.firstOrNull { it.first == state.liveVision }?.second ?: "Görüntü")
        }
        DropdownMenu(expanded = visionOpen, onDismissRequest = { visionOpen = false }) {
          visions.forEach { (value, label) ->
            DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                  Engine.setLiveVision(value)
                  visionOpen = false
                },
            )
          }
        }
      }
      Text(
          "İki kare arasında kamera kapalıdır. Konuşmayı bitirmek için: “teşekkürler dostum”, " +
              "“görüşürüz” ya da “tamam bitti” de veya üç dakika konuşma. Bağlantı başarısız " +
              "olursa sonraki modeli dene.",
          style = MaterialTheme.typography.bodySmall,
      )
      TextButton(onClick = { Engine.clearGeminiKey() }) { Text("Gemini anahtarını sil") }
    } else {
      var draft by remember { mutableStateOf("") }
      OutlinedTextField(
          value = draft,
          onValueChange = { draft = it },
          label = { Text("Gemini anahtarı (aistudio.google.com)") },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
          modifier = Modifier.fillMaxWidth(),
      )
      Button(
          onClick = {
            Engine.setGeminiKey(draft)
            draft = ""
          },
          enabled = draft.isNotBlank(),
      ) {
        Text("Gemini anahtarını kaydet")
      }
    }
  }
}

@Composable
private fun StandbySection(state: UiState, onNotificationAccess: () -> Unit) {
  Section("3. Gözlükten başlatma") {
    SettingSwitch(
        title = "Bekleme modu",
        subtitle =
            "Konuşmayı gözlükten başlatır ve durdurur. Meta AI'de uzun basmayı “Müzik” " +
                "(Spotify) olarak ata. Telefon kilitliyken ya da ekran kapalıyken Spotify " +
                "başladığında uygulama müziği durdurur ve konuşmayı başlatır. “Hey Meta, müzik " +
                "çal” da aynı etkiyi yapmalı. Telefon elindeyken ya da arabada başlatılan " +
                "müziğe dokunulmaz. Gözlük takılıyken etkinleştir." +
                if (state.standbyAudio.isNotEmpty()) "\nİzlenen: ${state.standbyAudio}" else "",
        checked = state.standby,
        enabled = true,
        onChange = { Engine.setStandby(it) },
    )
    SettingSwitch(
        title = "Ekran açıkken de başlat",
        subtitle =
            "Hareket ya da “Hey Meta, müzik çal”, telefonu kullanıyor olsan bile Claude'u " +
                "başlatır. Buna karşılık, bekleme modu açık olduğu sürece gözlüğe gönderilen " +
                "her Spotify müziği Claude'u başlatır.",
        checked = state.triggerScreenOn,
        enabled = true,
        onChange = { Engine.setTriggerScreenOn(it) },
    )
    if (!state.mediaAccess) {
      OutlinedButton(onClick = onNotificationAccess) { Text("Bildirim erişimi ver") }
      Text(
          "Android hangi uygulamanın müzik çaldığını yalnızca bu erişimle bildirir. Uygulama " +
              "hiçbir bildirimi okumaz. Anahtar griyse önce Ayarlar → Uygulamalar → " +
              "Gözlük Claude → ⋮ → Kısıtlanmış ayarlara izin ver yolunu aç.",
          style = MaterialTheme.typography.bodySmall,
      )
    }
    OutlinedTextField(
        value = state.triggerPackage,
        onValueChange = { Engine.setTriggerPackage(it.trim()) },
        label = { Text("Başlatıcı müzik uygulaması (paket)") },
        supportingText = { Text("Spotify: com.spotify.music. Bekleme modu kapalıyken değiştir.") },
        singleLine = true,
        enabled = !state.standby,
        modifier = Modifier.fillMaxWidth(),
    )
    NumberField(
        value = state.idleSeconds,
        label = "X saniye soru gelmezse otomatik durdur (0 = asla)",
        onChange = { Engine.setIdleSeconds(it) },
    )
  }
}

@Composable
private fun SettingsSection(state: UiState) {
  Section("Ayarlar") {
    Text(
        "Konuşma durmuşken değiştir; bir sonraki başlatmada uygulanır.",
        style = MaterialTheme.typography.bodySmall,
    )
    SettingSwitch(
        title = "Gözlük mikrofonu",
        subtitle = "Gözlük telefondan daha kötü duyuyorsa kapat.",
        checked = state.glassesMic,
        enabled = !state.running,
        onChange = { Engine.setGlassesMic(it) },
    )
    SettingSwitch(
        title = "Video karesi yerine fotoğraf",
        subtitle =
            "Claude baktığında: küçük bir yazıyı ya da etiketi okumak için daha net, ama " +
                "daha yavaş.",
        checked = state.photoMode,
        enabled = !state.running,
        onChange = { Engine.setPhotoMode(it) },
    )
    TranslateSettings(state)
    VoiceSettings(state)
    OutlinedTextField(
        value = state.language,
        onValueChange = { Engine.setLanguage(it.trim()) },
        label = { Text("Konuşma dili") },
        supportingText = { Text("Ses tanıma ve ses sentezi: tr-TR, en-US, de-DE…") },
        singleLine = true,
        enabled = !state.running,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = state.vocabulary,
        onValueChange = { Engine.setVocabulary(it) },
        label = { Text("Özel adlar") },
        supportingText = {
          Text(
              "Firma, kişi ve ürün adları; virgülle ya da her satıra bir tane. Claude, ses " +
                  "tanımanın yanlış yazdığı adları bunlara göre düzeltir. Yalnızca bu telefonda saklanır.",
          )
        },
        minLines = 3,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
private fun TranslateSettings(state: UiState) {
  SettingSwitch(
      title = "Çeviri modu",
      subtitle =
          "Uygulama karşındakinin dilinde dinler ve çeviriyi sana Türkçe okur (Claude " +
              "Sonnet). Google motorunda bu dilin yüklü olması gerekir: Speech Services by " +
              "Google → Diller.",
      checked = state.translateMode,
      enabled = true,
      onChange = { Engine.setTranslateMode(it) },
  )
  if (state.translateMode) {
    var expanded by remember { mutableStateOf(false) }
    val languages =
        listOf(
            "en-US" to "İngilizce",
            "fr-FR" to "Fransızca",
            "ru-RU" to "Rusça",
            "ko-KR" to "Korece",
            "ja-JP" to "Japonca",
            "zh-CN" to "Çince (Mandarin)",
            "es-ES" to "İspanyolca",
            "de-DE" to "Almanca",
            "it-IT" to "İtalyanca",
            "pt-PT" to "Portekizce",
            "ar-SA" to "Arapça",
        )
    val label =
        languages.firstOrNull { it.first == state.partnerLanguage }?.second ?: state.partnerLanguage
    Box {
      OutlinedButton(onClick = { expanded = true }, enabled = !state.running) {
        Text("Karşındakinin dili: $label")
      }
      DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        languages.forEach { (tag, name) ->
          DropdownMenuItem(
              text = { Text(name) },
              onClick = {
                Engine.setPartnerLanguage(tag)
                expanded = false
              },
          )
        }
      }
    }
  }
}

@Composable
private fun VoiceSettings(state: UiState) {
  var expanded by remember { mutableStateOf(false) }
  val current =
      state.voices.firstOrNull { it.first == state.voiceName }?.second ?: "Varsayılan ses"
  Text("Claude'un sesi", style = MaterialTheme.typography.titleSmall)
  Box {
    OutlinedButton(onClick = { expanded = true }) { Text(current) }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      DropdownMenuItem(
          text = { Text("Varsayılan ses") },
          onClick = {
            Engine.setVoice("")
            expanded = false
          },
      )
      state.voices.forEach { (name, label) ->
        DropdownMenuItem(
            text = { Text(label) },
            onClick = {
              Engine.setVoice(name)
              expanded = false
            },
        )
      }
    }
  }
  Text("Hız: %.1f×".format(state.speechRate), style = MaterialTheme.typography.bodySmall)
  androidx.compose.material3.Slider(
      value = state.speechRate,
      onValueChange = { Engine.setSpeechRate((it * 10).toInt() / 10f) },
      valueRange = 0.6f..1.8f,
      steps = 11,
  )
  OutlinedButton(onClick = { Engine.previewVoice() }) { Text("Dinle") }
  Text(
      "Bir sonraki konuşmada uygulanır. Başka sesler Android ayarlarındaki Metin okuma " +
          "(TTS) bölümünden yüklenebilir.",
      style = MaterialTheme.typography.bodySmall,
  )
}

@Composable
private fun NumberField(value: Int, label: String, onChange: (Int) -> Unit) {
  var draft by remember(value) { mutableStateOf(value.toString()) }
  OutlinedTextField(
      value = draft,
      onValueChange = { text ->
        draft = text.filter { it.isDigit() }.take(6)
        draft.toIntOrNull()?.let(onChange)
      },
      label = { Text(label) },
      singleLine = true,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
      modifier = Modifier.fillMaxWidth(),
  )
}

@Composable
private fun NotesSection(state: UiState) {
  val context = androidx.compose.ui.platform.LocalContext.current
  var notes by remember { mutableStateOf(emptyList<Notes.Note>()) }
  androidx.compose.runtime.LaunchedEffect(state.notesVersion) {
    notes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Notes.list(context) }
  }
  Section("Notlar") {
    Text(
        "“Park yerini kaydet” ya da “Bu tabloyu kaydet” de; sonra “Arabam nerede?” diye sor. " +
            "Fotoğraflar galeride GozlukClaude albümünde, metinler Belgeler/GozlukClaude klasöründe.",
        style = MaterialTheme.typography.bodySmall,
    )
    if (notes.isEmpty()) Text("Henüz not yok.", style = MaterialTheme.typography.bodySmall)
    notes.take(30).forEach { note ->
      Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(Notes.describe(note).substringBefore('\n'), style = MaterialTheme.typography.titleSmall)
          Text(note.text, style = MaterialTheme.typography.bodyMedium)
          note.address?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
          Row {
            note.mapLink?.let { link ->
              TextButton(
                  onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                  },
              ) {
                Text("Haritada aç")
              }
            }
            note.photo?.let { photo ->
              TextButton(
                  onClick = {
                    runCatching {
                      context.startActivity(
                          Intent(Intent.ACTION_VIEW)
                              .setDataAndType(Uri.parse(photo), "image/jpeg")
                              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                      )
                    }
                  },
              ) {
                Text("Fotoğraf")
              }
            }
            TextButton(
                onClick = {
                  Notes.delete(context, note.id)
                  Engine.noteDeleted()
                },
            ) {
              Text("Sil")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LogSection(state: UiState, onCopyLog: () -> Unit, onShareLog: () -> Unit) {
  Section("Günlük") {
    Button(onClick = onShareLog) { Text("Günlüğü gönder") }
    TextButton(onClick = onCopyLog) { Text("Günlüğü kopyala") }
    Text(
        "Günlük, uygulama kapansa ya da çökse bile korunur. “Gönder” paylaşım menüsünü açar: " +
            "e-posta, WhatsApp ya da Claude ile sohbete yapıştır.",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        state.log.takeLast(60).joinToString("\n"),
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    )
  }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
  Card(modifier = Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      content()
    }
  }
}

@Composable
private fun StatusLine(ok: Boolean, text: String) {
  Text(
      (if (ok) "✓ " else "○ ") + text,
      color = if (ok) Accent else MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title)
      Text(subtitle, style = MaterialTheme.typography.bodySmall)
    }
    Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
  }
}
