package com.kaderkodu.danismanlik

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.PurchasesUpdatedListener
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

// ************************************************************************************
// LÜTFEN BU İKİ SATIRI, FIREBASE'DE OLUŞTURDUĞUNUZ KENDİ ADMIN BİLGİLERİNİZLE DEĞİŞTİRİN
// ************************************************************************************
private const val ADMIN_EMAIL = "kaderkodu28@gmail.com"
private const val ADMIN_PASSWORD = "246854"


// Numerology-inspired Color Palette
private val DarkPurple = Color(0xFF1A0A2A)
private val MysticOrchid = Color(0xFF3C1F6E)
private val GoldAccent = Color(0xFFFFD700)
private val LightLavender = Color(0xFFEADDFF)
private val DarkGrey = Color(0xFF1C1B1F)

@OptIn(ExperimentalMaterial3Api::class)
private val NumerologyDarkColorScheme = darkColorScheme(
    primary = MysticOrchid,
    secondary = GoldAccent,
    background = DarkPurple,
    surface = DarkGrey,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = LightLavender,
    onSurface = LightLavender,
    primaryContainer = MysticOrchid,
    secondaryContainer = GoldAccent,
    tertiary = GoldAccent
)

@Composable
fun KaderKoduTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = NumerologyDarkColorScheme,
        typography = Typography(),
        content = content
    )
}

data class Kayit(
    val docId: String = "", // Firestore document ID
    val isim: String = "",
    val dogumTarihi: String = "",
    val partnerAdi: String = "",
    val eposta: String = "",
    val il: String = "",
    val ilce: String = "",
    val acikAdres: String = "",
    val telefon: String = "",
    val teslimatYontemi: String = "",
    val tarih: Long = 0L,
    val uid: String = "",
    val adminMesaji: String = "", // New field for admin message
    val fcmToken: String = "" // FCM token for push notifications
)

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private lateinit var billingClient: BillingClient

    private val purchasesUpdatedListener =
        PurchasesUpdatedListener { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null) {
                for (purchase in purchases) {
                    viewModel.onPurchaseAcknowledged(purchase, billingClient)
                }
            }
        }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            // FCM SDK (and your app) can post notifications.
        } else {
            // Inform the user that your app will not show notifications.
            Toast.makeText(this, "Notifications are disabled.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Default Channel"
            val descriptionText = "Default Channel for notifications"
            val importance = NotificationManager.IMPORTANCE_DEFAULT
            val channel = NotificationChannel("default_channel_id", name, importance).apply {
                description = descriptionText
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FirebaseApp.initializeApp(this)

        billingClient = BillingClient.newBuilder(this)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases()
            .build()

        viewModel.initBillingClient(billingClient)

        createNotificationChannel()
        askNotificationPermission()

        setContent {
            KaderKoduTheme {
                val uiState by viewModel.uiState.collectAsState()
                when (uiState.currentScreen) {
                    Screen.MAIN -> App(viewModel, billingClient)
                    Screen.ADMIN -> AdminScreen(viewModel)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(viewModel: MainViewModel, billingClient: BillingClient) {
    val uiState by viewModel.uiState.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current as Activity
    val auth = remember { FirebaseAuth.getInstance() }
    val gunFormat = remember { SimpleDateFormat("dd.MM.yyyy", Locale.forLanguageTag("tr-TR")) }

    var isim by remember { mutableStateOf("") }
    var dogumTarihi by remember { mutableStateOf("") }
    var partnerAdi by remember { mutableStateOf("") }
    var eposta by remember { mutableStateOf("") }
    var il by remember { mutableStateOf("") }
    var ilce by remember { mutableStateOf("") }
    var acikAdres by remember { mutableStateOf("") }
    var telefon by remember { mutableStateOf("") }
    var teslimatYontemi by remember { mutableStateOf("") }
    var consented by remember { mutableStateOf(false) }
    var showAdminDialog by remember { mutableStateOf(false) }

    var adminPassword by remember { mutableStateOf("") }

    var isimError by remember { mutableStateOf(false) }
    var dogumTarihiError by remember { mutableStateOf(false) }
    var epostaError by remember { mutableStateOf(false) }
    var teslimatYontemiError by remember { mutableStateOf(false) }
    var ilError by remember { mutableStateOf(false) }
    var ilceError by remember { mutableStateOf(false) }
    var acikAdresError by remember { mutableStateOf(false) }
    var telefonError by remember { mutableStateOf(false) }

    if (showAdminDialog) {
        AlertDialog(
            onDismissRequest = { showAdminDialog = false },
            title = { Text("Admin Girişi") },
            text = {
                OutlinedTextField(
                    value = adminPassword,
                    onValueChange = { adminPassword = it },
                    label = { Text("Şifre") },
                    visualTransformation = PasswordVisualTransformation()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (adminPassword == "246854") {
                            auth.signInWithEmailAndPassword(ADMIN_EMAIL, ADMIN_PASSWORD)
                                .addOnCompleteListener { task ->
                                    if (task.isSuccessful) {
                                        viewModel.navigateTo(Screen.ADMIN)
                                        showAdminDialog = false
                                    } else {
                                        Toast.makeText(context, "Firebase admin girişi başarısız. Lütfen MainActivity dosyasındaki ADMIN_EMAIL ve ADMIN_PASSWORD alanlarını kontrol edin.", Toast.LENGTH_LONG).show()
                                    }
                                }
                        } else {
                            Toast.makeText(context, "Şifre yanlış.", Toast.LENGTH_SHORT).show()
                        }
                        adminPassword = ""
                    }
                ) {
                    Text("Giriş")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAdminDialog = false }) {
                    Text("İptal")
                }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("KADER KODU", fontSize = 24.sp, fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = GoldAccent
                )
            )
        },
        content = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(it)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Text(
                        text = "Numeroloji Analizi",
                        style = MaterialTheme.typography.headlineMedium,
                        color = GoldAccent,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 24.dp)
                    )
                }

                val recordsWithAdminMessages = uiState.records.filter { it.adminMesaji.isNotBlank() }
                if (recordsWithAdminMessages.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(bottom = 16.dp)) {
                            Text(
                                "Yöneticiden Gelen Mesajlar",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = GoldAccent,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                    }
                    items(recordsWithAdminMessages) { record ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(
                                    text = "${gunFormat.format(Date(record.tarih))} tarihli analiziniz için mesaj:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = record.adminMesaji,
                                    style = MaterialTheme.typography.bodyLarge
                                )
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = isim,
                        onValueChange = { isim = it; isimError = false; viewModel.onNameChange(it) },
                        label = { Text("İsim Soyisim") },
                        leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                        isError = isimError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }

                item {
                    OutlinedTextField(
                        value = dogumTarihi,
                        onValueChange = { dogumTarihi = it; dogumTarihiError = false; viewModel.onBirthDateChange(it) },
                        label = { Text("Doğum Tarihi (gg.aa.yyyy)") },
                        leadingIcon = { Icon(Icons.Filled.CalendarToday, contentDescription = null) },
                        isError = dogumTarihiError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }

                item {
                    OutlinedTextField(
                        value = partnerAdi,
                        onValueChange = { partnerAdi = it; viewModel.onPartnerNameChange(it) },
                        label = { Text("Partner Adı (isteğe bağlı)") },
                        leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }

                item {
                    OutlinedTextField(
                        value = eposta,
                        onValueChange = { eposta = it; epostaError = false; viewModel.onEmailChange(it) },
                        label = { Text("E-posta Adresi") },
                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                        isError = epostaError,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp)
                    )
                }
                item {
                    Column(Modifier.fillMaxWidth()) {
                        Text("Analiz Sonucunuzu Nasıl Gönderelim", modifier = Modifier.padding(bottom = 8.dp), color = if (teslimatYontemiError) MaterialTheme.colorScheme.error else Color.Unspecified)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    teslimatYontemi = "online_seans"
                                    viewModel.onDeliveryMethodChange("online_seans")
                                    teslimatYontemiError = false
                                }
                                .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = teslimatYontemi == "online_seans",
                                onClick = {
                                    teslimatYontemi = "online_seans"
                                    viewModel.onDeliveryMethodChange("online_seans")
                                    teslimatYontemiError = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Online Seans")
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    teslimatYontemi = "eposta"
                                    viewModel.onDeliveryMethodChange("eposta")
                                    teslimatYontemiError = false
                                }
                                .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = teslimatYontemi == "eposta",
                                onClick = {
                                    teslimatYontemi = "eposta"
                                    viewModel.onDeliveryMethodChange("eposta")
                                    teslimatYontemiError = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("E-posta ile Gönderim")
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    teslimatYontemi = "adrese_teslim"
                                    viewModel.onDeliveryMethodChange("adrese_teslim")
                                    teslimatYontemiError = false
                                }
                                .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = teslimatYontemi == "adrese_teslim",
                                onClick = {
                                    teslimatYontemi = "adrese_teslim"
                                    viewModel.onDeliveryMethodChange("adrese_teslim")
                                    teslimatYontemiError = false
                                }
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Adrese Teslim")
                        }
                    }
                }

                if (teslimatYontemi == "adrese_teslim") {
                    item {
                        OutlinedTextField(
                            value = il,
                            onValueChange = { il = it; ilError = false; viewModel.onCityChange(it) },
                            label = { Text("İl") },
                            leadingIcon = { Icon(Icons.Filled.LocationCity, contentDescription = null) },
                            isError = ilError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 16.dp)
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = ilce,
                            onValueChange = { ilce = it; ilceError = false; viewModel.onDistrictChange(it) },
                            label = { Text("İlçe") },
                            isError = ilceError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = acikAdres,
                            onValueChange = { acikAdres = it; acikAdresError = false; viewModel.onAddressChange(it) },
                            label = { Text("Açık Adres") },
                            isError = acikAdresError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 16.dp),
                            maxLines = 3
                        )
                    }
                    item {
                        OutlinedTextField(
                            value = telefon,
                            onValueChange = { telefon = it; telefonError = false },
                            label = { Text("Telefon Numarası") },
                            leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                            isError = telefonError,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        )
                    }
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp)
                    ) {
                        Checkbox(
                            checked = consented,
                            onCheckedChange = {
                                consented = it
                                viewModel.onKvkkChange(it)
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Kişisel verilerimin işlenmesine ve analiz sonuçlarımın belirtilen yöntemle tarafıma ulaştırılmasına izin veriyorum.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                item {
                    Button(
                        onClick = {
                            isimError = isim.isBlank()
                            dogumTarihiError = dogumTarihi.isBlank()
                            epostaError = eposta.isBlank()
                            teslimatYontemiError = teslimatYontemi.isBlank()
                            if (teslimatYontemi == "adrese_teslim") {
                                ilError = il.isBlank()
                                ilceError = ilce.isBlank()
                                acikAdresError = acikAdres.isBlank()
                                telefonError = telefon.isBlank()
                            }

                            val hasError = isimError || dogumTarihiError || epostaError || teslimatYontemiError || (teslimatYontemi == "adrese_teslim" && (ilError || ilceError || acikAdresError || telefonError))

                            if (!hasError && consented) {
                                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                                    val kayit = Kayit(
                                        isim = isim,
                                        dogumTarihi = dogumTarihi,
                                        partnerAdi = partnerAdi,
                                        eposta = eposta,
                                        il = il,
                                        ilce = ilce,
                                        acikAdres = acikAdres,
                                        telefon = telefon,
                                        teslimatYontemi = teslimatYontemi,
                                        tarih = System.currentTimeMillis(),
                                        fcmToken = token
                                    )
                                    if (uiState.isSubscribed) {
                                        viewModel.addRecord(kayit)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Analiz talebiniz başarıyla alındı.")
                                        }
                                    } else {
                                        viewModel.launchBilling(context, billingClient)
                                    }
                                }
                            }
                        },
                        enabled = consented,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                    ) {
                        Text(if (uiState.isSubscribed) "Analiz İsteği Gönder" else "Satın Al ve Gönder (${uiState.currentPrice})")
                    }
                }
                item {
                    TextButton(onClick = { showAdminDialog = true }) {
                        Text("Admin Paneli")
                    }
                }
            }
        }
    )
}

@Composable
private fun DetailItem(label: String, value: String) {
    if (value.isNotBlank()) {
        Row(modifier = Modifier.padding(bottom = 4.dp)) {
            Text(
                text = "$label:",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(120.dp) // For alignment
            )
            Text(
                text = value,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val gunFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.forLanguageTag("tr-TR")) }
    var showMessageDialog by remember { mutableStateOf(false) }
    var messageText by remember { mutableStateOf("") }
    var selectedKayit by remember { mutableStateOf<Kayit?>(null) }

    if (showMessageDialog && selectedKayit != null) {
        AlertDialog(
            onDismissRequest = { showMessageDialog = false },
            title = { Text("Mesaj Gönder: ${selectedKayit?.isim}") },
            text = {
                OutlinedTextField(
                    value = messageText,
                    onValueChange = { messageText = it },
                    label = { Text("Mesajınız") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.sendMessage(selectedKayit!!, messageText)
                        showMessageDialog = false
                        messageText = ""
                    }
                ) {
                    Text("Gönder")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMessageDialog = false }) {
                    Text("İptal")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Admin Paneli - Tüm Kayıtlar") },
                navigationIcon = {
                    IconButton(onClick = {
                        FirebaseAuth.getInstance().signOut()
                        viewModel.navigateTo(Screen.MAIN)
                    }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Geri")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = GoldAccent
                )
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(it)
                .padding(16.dp)
        ) {
            if (uiState.isLoading) {
                item { Text("Yükleniyor...") }
            } else if (uiState.error != null) {
                item { Text("Hata: ${uiState.error}") }
            } else {
                items(uiState.allRecords) { k ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)),
                        shape = MaterialTheme.shapes.large
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            DetailItem("İsim", k.isim)
                            DetailItem("Doğum Tarihi", k.dogumTarihi)
                            DetailItem("Partner Adı", k.partnerAdi)
                            DetailItem("E-posta", k.eposta)
                            DetailItem("Teslimat", k.teslimatYontemi)
                            if (k.teslimatYontemi == "adrese_teslim") {
                                DetailItem("İl", k.il)
                                DetailItem("İlçe", k.ilce)
                                DetailItem("Adres", k.acikAdres)
                                DetailItem("Telefon", k.telefon)
                            }
                            DetailItem("Tarih", gunFormat.format(Date(k.tarih)))
                             if (k.adminMesaji.isNotBlank()) {
                                DetailItem("Gönderilen Mesaj", k.adminMesaji)
                            }
                            Button(onClick = {
                                selectedKayit = k
                                messageText = k.adminMesaji // Show existing message in the dialog
                                showMessageDialog = true
                            }) {
                                Text(if (k.adminMesaji.isBlank()) "Mesaj Gönder" else "Mesajı Düzenle")
                            }
                        }
                    }
                }
            }
        }
    }
}
