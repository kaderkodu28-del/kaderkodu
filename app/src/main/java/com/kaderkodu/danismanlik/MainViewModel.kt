package com.kaderkodu.danismanlik

import android.app.Activity
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.queryProductDetails
import com.android.billingclient.api.queryPurchasesAsync
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Screen {
    MAIN,
    ADMIN
}

class MainViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(UiState())
    val uiState = _uiState.asStateFlow()

    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()

    private val ADMIN_UID = "7pzG78H8BbNuAq7JsTZU8ey6OQY2"

    private var allRecordsListener: ListenerRegistration? = null
    private var lastRecordListener: ListenerRegistration? = null

    init {
        signInAnonymously()
        updatePrice()
    }

    override fun onCleared() {
        super.onCleared()
        detachAllRecordsListener()
        detachLastRecordListener()
    }

    private fun updatePrice() {
        val state = _uiState.value
        val price = if (state.teslimatYontemi == "online_seans") {
            "3600 ₺"
        } else {
            state.productDetailsMap[state.teslimatYontemi]?.oneTimePurchaseOfferDetails?.formattedPrice ?: "..."
        }
        _uiState.update { it.copy(currentPrice = price) }
    }

    fun initBillingClient(billingClient: BillingClient) {
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    viewModelScope.launch {
                        val purchasesParams = QueryPurchasesParams.newBuilder()
                            .setProductType(BillingClient.ProductType.INAPP)
                            .build()
                        val purchasesResult = billingClient.queryPurchasesAsync(purchasesParams)
                        if (purchasesResult.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            val isSubscribed = purchasesResult.purchasesList.isNotEmpty()
                            _uiState.update { it.copy(isSubscribed = isSubscribed) }
                        }

                        val productList = listOf(
                            QueryProductDetailsParams.Product.newBuilder()
                                .setProductId("eposta")
                                .setProductType(BillingClient.ProductType.INAPP)
                                .build(),
                            QueryProductDetailsParams.Product.newBuilder()
                                .setProductId("adrese_teslim")
                                .setProductType(BillingClient.ProductType.INAPP)
                                .build(),
                            QueryProductDetailsParams.Product.newBuilder()
                                .setProductId("online_seans")
                                .setProductType(BillingClient.ProductType.INAPP)
                                .build()
                        )
                        val productDetailsParams = QueryProductDetailsParams.newBuilder().setProductList(productList)

                        val productDetailsResult = billingClient.queryProductDetails(productDetailsParams.build())
                        if (productDetailsResult.billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                            val detailsList = productDetailsResult.productDetailsList
                            if (detailsList.isNullOrEmpty()) {
                                _uiState.update { it.copy(error = "Ürünler Play Store'da bulunamadı.") }
                            } else {
                                setProductDetails(detailsList)
                            }
                        } else {
                            _uiState.update { it.copy(error = "Ürün detayları alınamadı: ${productDetailsResult.billingResult.debugMessage}") }
                        }
                    }
                } else {
                    _uiState.update { it.copy(error = "Fatura servisine bağlanılamadı: ${billingResult.debugMessage}") }
                }
            }

            override fun onBillingServiceDisconnected() {
                // Try to restart the connection on the next user action.
            }
        })
    }

    private fun signInAnonymously() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            auth.signInAnonymously().addOnSuccessListener { authResult ->
                val uid = authResult.user?.uid
                Log.d("AdminSetup", "Current User UID: $uid")
                val isAdmin = uid == ADMIN_UID
                _uiState.update { state ->
                    state.copy(
                        uid = uid,
                        isAdmin = isAdmin,
                    )
                }
                attachLastRecordListener()
            }.addOnFailureListener {
                _uiState.update { state -> state.copy(isLoading = false, error = it.message) }
            }
        }
    }

    private fun attachLastRecordListener() {
        if (lastRecordListener != null) return
        val uid = _uiState.value.uid ?: return
        
        _uiState.update { it.copy(isLoading = true) }
        lastRecordListener = db.collection("kayitlar")
            .whereEqualTo("uid", uid)
            .orderBy("tarih", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    _uiState.update { it.copy(error = e.message, isLoading = false) }
                    return@addSnapshotListener
                }
                val records = snap?.documents?.mapNotNull { doc ->
                    doc.toObject<Kayit>()?.copy(docId = doc.id)
                } ?: emptyList()
                _uiState.update { it.copy(records = records, isLoading = false) }
            }
    }

    private fun detachLastRecordListener() {
        lastRecordListener?.remove()
        lastRecordListener = null
    }

    fun fetchAllRecords() {
        if (allRecordsListener != null) return

        _uiState.update { it.copy(isLoading = true, error = null) }
        allRecordsListener = db.collection("kayitlar")
            .orderBy("tarih", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    val errorMessage = if (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        "Firebase izni reddedildi. Firestore kurallarınızın, kimliği doğrulanmış bir yönetici kullanıcının tüm kayıtları okumasına izin verdiğinden emin olun."
                    } else {
                        e.message
                    }
                    _uiState.update { it.copy(error = errorMessage, isLoading = false) }
                    return@addSnapshotListener
                }
                 val records = snap?.documents?.mapNotNull { doc ->
                    doc.toObject<Kayit>()?.copy(docId = doc.id)
                } ?: emptyList()
                _uiState.update { it.copy(allRecords = records, isLoading = false) }
            }
    }

    private fun detachAllRecordsListener() {
        allRecordsListener?.remove()
        allRecordsListener = null
        _uiState.update { it.copy(allRecords = emptyList()) }
    }

    fun addRecord(kayit: Kayit) {
        val uid = _uiState.value.uid ?: return
        val kayitWithUid = kayit.copy(uid = uid)
        db.collection("kayitlar").add(kayitWithUid)
            .addOnFailureListener { ex ->
                _uiState.update { it.copy(error = ex.message) }
            }
    }
    
    fun sendMessage(kayit: Kayit, message: String) {
        if (kayit.docId.isBlank()) return
        db.collection("kayitlar").document(kayit.docId)
            .update("adminMesaji", message)
            .addOnFailureListener { ex ->
                _uiState.update { it.copy(error = ex.message) }
            }
    }


    fun onPurchaseAcknowledged(purchase: Purchase, billingClient: BillingClient) {
        viewModelScope.launch {
            val acknowledgePurchaseParams = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            billingClient.acknowledgePurchase(acknowledgePurchaseParams) { billingResult ->
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    saveToFirestore()
                }
            }
        }
    }

    fun saveToFirestore() {
        val uid = _uiState.value.uid ?: return
        _uiState.update { it.copy(isLoading = true) }
        val yeni = Kayit(
            uid = uid,
            isim = _uiState.value.isim,
            dogumTarihi = _uiState.value.dogumTarihi,
            partnerAdi = _uiState.value.partnerAdi,
            eposta = _uiState.value.eposta,
            il = _uiState.value.il,
            ilce = _uiState.value.ilce,
            acikAdres = _uiState.value.acikAdres,
            teslimatYontemi = _uiState.value.teslimatYontemi,
            tarih = com.google.firebase.Timestamp.now().toDate().time
        )
        db.collection("kayitlar")
            .add(yeni)
            .addOnSuccessListener {
                viewModelScope.launch {
                    _uiState.update { state -> state.copy(showSnackbar = true, snackbarMessage = "Kaydınız başarıyla alınmıştır") }
                }
                _uiState.update {
                    it.copy(
                        isim = "",
                        dogumTarihi = "",
                        partnerAdi = "",
                        eposta = "",
                        il = "",
                        ilce = "",
                        acikAdres = "",
                        teslimatYontemi = "eposta",
                        error = null,
                        isLoading = false,
                        isSubscribed = true
                    )
                }
                updatePrice()
            }
            .addOnFailureListener { ex -> _uiState.update { it.copy(error = ex.message, isLoading = false) } }
    }

    fun onNameChange(name: String) {
        _uiState.update { it.copy(isim = name) }
    }

    fun onBirthDateChange(birthDate: String) {
        _uiState.update { it.copy(dogumTarihi = birthDate) }
    }

    fun onPartnerNameChange(partnerName: String) {
        _uiState.update { it.copy(partnerAdi = partnerName) }
    }

    fun onEmailChange(email: String) {
        _uiState.update { it.copy(eposta = email) }
    }

    fun onCityChange(city: String) {
        _uiState.update { it.copy(il = city) }
    }

    fun onDistrictChange(district: String) {
        _uiState.update { it.copy(ilce = district) }
    }

    fun onAddressChange(address: String) {
        _uiState.update { it.copy(acikAdres = address) }
    }

    fun onDeliveryMethodChange(deliveryMethod: String) {
        _uiState.update { it.copy(teslimatYontemi = deliveryMethod) }
        updatePrice()
    }

    fun onKvkkChange(isAgreed: Boolean) {
        _uiState.update { it.copy(kvkkOkundu = isAgreed) }
    }

    fun onSnackbarShown() {
        _uiState.update { it.copy(showSnackbar = false, snackbarMessage = "") }
    }

    fun navigateTo(screen: Screen) {
        if (_uiState.value.currentScreen == screen) return

        when (screen) {
            Screen.ADMIN -> {
                detachLastRecordListener()
                fetchAllRecords()
            }
            Screen.MAIN -> {
                detachAllRecordsListener()
                attachLastRecordListener()
            }
        }
        _uiState.update { it.copy(currentScreen = screen) }
    }

    fun onAdminAction(kayit: Kayit?) {
        _uiState.update { it.copy(selectedKayitForAction = kayit) }
    }

    fun launchBilling(activity: Activity, billingClient: BillingClient) {
        if (!_uiState.value.kvkkOkundu) {
            _uiState.update { it.copy(error = "Lütfen kişisel verilerin işlenmesini onaylayın.") }
            return
        }
        if (_uiState.value.teslimatYontemi == "eposta" && _uiState.value.eposta.isBlank()) {
            _uiState.update { it.copy(error = "E-posta seçildi, e-posta boş olamaz.") }
            return
        }
        if (_uiState.value.teslimatYontemi == "adrese_teslim" && (_uiState.value.acikAdres.isBlank() || _uiState.value.il.isBlank() || _uiState.value.ilce.isBlank())) {
            _uiState.update { it.copy(error = "Adrese teslim seçildi, il, ilçe ve adres boş olamaz.") }
            return
        }

        val productId = _uiState.value.teslimatYontemi

        val productDetails = productId?.let { _uiState.value.productDetailsMap[it] }

        if (productDetails != null) {
            val productDetailsParamsList = listOf(
                BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(productDetails)
                    .build()
            )
            val billingFlowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(productDetailsParamsList)
                .build()
            billingClient.launchBillingFlow(activity, billingFlowParams)
        } else {
            // Fiyatı 3600TL olan online seans için manuel işlem yap
            if (_uiState.value.teslimatYontemi == "online_seans") {
                saveToFirestore()
            } else {
                _uiState.update { it.copy(error = "Ürün bulunamadı: $productId") }
            }
        }
    }

    fun setProductDetails(productDetails: List<ProductDetails>) {
        _uiState.update { it.copy(productDetailsMap = productDetails.associateBy { it.productId }) }
        updatePrice()
    }
}

data class UiState(
    val uid: String? = null,
    val isim: String = "",
    val dogumTarihi: String = "",
    val partnerAdi: String = "",
    val eposta: String = "",
    val il: String = "",
    val ilce: String = "",
    val acikAdres: String = "",
    val teslimatYontemi: String = "eposta",
    val kvkkOkundu: Boolean = false,
    val records: List<Kayit> = emptyList(),
    val error: String? = null,
    val showSnackbar: Boolean = false,
    val snackbarMessage: String = "",
    val productDetailsMap: Map<String, ProductDetails> = emptyMap(),
    val isLoading: Boolean = false,
    val currentPrice: String = "...",
    val isAdmin: Boolean = false,
    val allRecords: List<Kayit> = emptyList(),
    val currentScreen: Screen = Screen.MAIN,
    val selectedKayitForAction: Kayit? = null,
    val isSubscribed: Boolean = false
)
