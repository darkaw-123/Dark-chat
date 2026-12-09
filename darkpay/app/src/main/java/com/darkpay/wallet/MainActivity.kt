package com.darkpay.wallet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private const val SB_URL = "https://muwgrekfrkjsbvvefaqf.supabase.co"
private const val SB_KEY = "sb_publishable_Vnw5bWBRVKdl7KspTIlgvQ_9ykB7Atf"
private val Ink = Color(0xFF080B14)
private val Panel = Color(0xFF151B2A)
private val Purple = Color(0xFF9565FF)
private val Mint = Color(0xFF35D6A4)
private val client = OkHttpClient()

private object WalletApi {
    var accessToken: String? = null
    var refreshToken: String? = null
    var userId: String? = null
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun restore(activity: ComponentActivity): Boolean {
        val p = activity.getSharedPreferences("darkpay_session", 0)
        accessToken = p.getString("access", null)
        refreshToken = p.getString("refresh", null)
        userId = p.getString("uid", null)
        return !accessToken.isNullOrBlank() && !userId.isNullOrBlank()
    }
    fun save(activity: ComponentActivity, data: JSONObject) {
        accessToken = data.optString("access_token").takeIf { it.isNotBlank() }
        refreshToken = data.optString("refresh_token").takeIf { it.isNotBlank() }
        userId = data.optJSONObject("user")?.optString("id") ?: userId
        activity.getSharedPreferences("darkpay_session", 0).edit()
            .putString("access", accessToken).putString("refresh", refreshToken).putString("uid", userId).apply()
    }
    fun clear(activity: ComponentActivity) {
        accessToken = null; refreshToken = null; userId = null
        activity.getSharedPreferences("darkpay_session", 0).edit().clear().apply()
    }
    private suspend fun call(path: String, method: String = "GET", body: JSONObject? = null, auth: Boolean = true, prefer: String? = null): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(SB_URL + path).header("apikey", SB_KEY)
            .header("Authorization", "Bearer " + (if (auth) accessToken ?: SB_KEY else SB_KEY))
        if (body != null) builder.method(method, body.toString().toRequestBody(jsonType))
        else if (method != "GET") builder.method(method, ByteArray(0).toRequestBody(null))
        if (body != null) builder.header("Content-Type", "application/json")
        if (prefer != null) builder.header("Prefer", prefer)
        client.newCall(builder.build()).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = try { JSONObject(raw).optString("msg").ifBlank { JSONObject(raw).optString("message") }.ifBlank { JSONObject(raw).optString("error_description") }.ifBlank { raw } } catch (_: Exception) { raw }
                throw IOException(message.ifBlank { "Server error ${response.code}" })
            }
            raw
        }
    }
    suspend fun signUp(phone: String, password: String, name: String, username: String): JSONObject {
        val data = JSONObject().put("full_name", name).put("username", username)
        val result = JSONObject(call("/auth/v1/signup", "POST", JSONObject().put("phone", phone).put("password", password).put("data", data), false))
        if (result.has("access_token")) saveFromAuth(result)
        return result
    }
    suspend fun verifyPhone(phone: String, otp: String): JSONObject {
        val result = JSONObject(call("/auth/v1/verify", "POST", JSONObject().put("phone", phone).put("token", otp).put("type", "sms"), false))
        saveFromAuth(result); return result
    }
    suspend fun signIn(phone: String, password: String): JSONObject {
        val result = JSONObject(call("/auth/v1/token?grant_type=password", "POST", JSONObject().put("phone", phone).put("password", password), false))
        saveFromAuth(result); return result
    }
    private fun saveFromAuth(data: JSONObject) {
        accessToken = data.optString("access_token")
        refreshToken = data.optString("refresh_token")
        userId = data.optJSONObject("user")?.optString("id")
    }
    fun persist(activity: ComponentActivity) {
        activity.getSharedPreferences("darkpay_session", 0).edit()
            .putString("access", accessToken).putString("refresh", refreshToken).putString("uid", userId).apply()
    }
    suspend fun profile(): JSONObject {
        val arr = JSONArray(call("/rest/v1/darkpay_profiles?id=eq.${userId}&select=id,full_name,username,phone,balance,status"))
        if (arr.length() == 0) throw IOException("Wallet profile is not ready. Please sign out and sign in again.")
        return arr.getJSONObject(0)
    }
    suspend fun transactions(): List<JSONObject> {
        val id = userId ?: return emptyList()
        val arr = JSONArray(call("/rest/v1/darkpay_transactions?or=(sender_id.eq.$id,recipient_id.eq.$id)&select=id,type,amount,status,created_at,reference&order=created_at.desc&limit=30"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }
    }
    suspend fun createRequest(type: String, amount: Double, method: String, destination: String) {
        val body = JSONObject().put("user_id", userId).put("type", type).put("amount", amount)
            .put("method", method).put("destination", destination).put("status", "pending")
        call("/rest/v1/darkpay_requests", "POST", body, true, "return=minimal")
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val hasSession = WalletApi.restore(this)
        setContent { DarkPayApp(this, hasSession) }
    }
}

@Composable
private fun DarkPayApp(activity: ComponentActivity, hasSession: Boolean) {
    var loggedIn by remember { mutableStateOf(hasSession) }
    var registering by remember { mutableStateOf(false) }
    var waitingOtp by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf<JSONObject?>(null) }
    var history by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("Bank transfer") }
    var destination by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun report(text: String, error: Boolean = false) { message = text; isError = error }
    fun loadWallet() {
        scope.launch {
            busy = true
            try { profile = WalletApi.profile(); history = WalletApi.transactions(); WalletApi.persist(activity); report("Wallet data loaded from Supabase.") }
            catch (e: Exception) { report(e.message ?: "Could not load wallet.", true) }
            busy = false
        }
    }
    LaunchedEffect(loggedIn) { if (loggedIn) loadWallet() }

    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Ink, surface = Panel)) {
        Surface(Modifier.fillMaxSize(), color = Ink) {
            if (!loggedIn) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("◈", color = Purple, fontSize = 60.sp, fontWeight = FontWeight.Black)
                    Text("DARK PAY", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                    Text("YOUR DIGITAL WALLET", color = Mint, fontSize = 11.sp, letterSpacing = 3.sp)
                    Spacer(Modifier.height(26.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                        Column(Modifier.fillMaxWidth().padding(20.dp)) {
                            Text(if (waitingOtp) "Verify mobile number" else if (registering) "Create your wallet" else "Welcome back", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(14.dp))
                            if (waitingOtp) {
                                Field(phone, { phone = it }, "Mobile number (+923...)")
                                Field(otp, { otp = it }, "SMS verification code", KeyboardType.Number)
                                ButtonWide("VERIFY & CREATE WALLET", busy) {
                                    scope.launch { busy = true; try { WalletApi.verifyPhone(phone, otp); WalletApi.persist(activity); waitingOtp = false; loggedIn = true; report("Mobile verified. Wallet created.") } catch(e:Exception){report(e.message ?: "Verification failed",true)}; busy=false }
                                }
                            } else {
                                if (registering) {
                                    Field(name, { name = it }, "Full name")
                                    Field(username, { username = it }, "Username")
                                }
                                Field(phone, { phone = it }, "Mobile number (+923...)")
                                Field(password, { password = it }, "Password", secret = true)
                                ButtonWide(if (registering) "CREATE ACCOUNT" else "LOGIN", busy) {
                                    scope.launch {
                                        busy = true
                                        try {
                                            if (registering) {
                                                val result = WalletApi.signUp(phone.trim(), password, name.trim(), username.trim())
                                                if (WalletApi.accessToken.isNullOrBlank()) { waitingOtp = true; report("A verification code was sent if phone confirmation is enabled.") }
                                                else { WalletApi.persist(activity); loggedIn = true; report("Account created. Your starting balance is Rs. 0.00.") }
                                            } else {
                                                WalletApi.signIn(phone.trim(), password); WalletApi.persist(activity); loggedIn = true; report("Signed in successfully.")
                                            }
                                        } catch(e:Exception) { report(e.message ?: "Authentication failed", true) }
                                        busy = false
                                    }
                                }
                                TextButton(onClick = { registering = !registering; report("") }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                    Text(if (registering) "Already have an account? Login" else "New user? Create account", color = Mint)
                                }
                            }
                        }
                    }
                    if (message.isNotBlank()) Text(message, color = if (isError) Color(0xFFFF8A8A) else Mint, modifier = Modifier.padding(top = 14.dp))
                    Text("Protected by Supabase Auth • New wallets start at Rs. 0.00", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(top = 24.dp))
                }
            } else {
                val p = profile
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentPadding = PaddingValues(top = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column { Text("DARK PAY", color = Mint, fontSize = 24.sp, fontWeight = FontWeight.Black); Text("DIGITAL WALLET", color = Color.LightGray, fontSize = 10.sp, letterSpacing = 2.sp) }
                            TextButton(onClick = { WalletApi.clear(activity); profile=null; loggedIn=false; report("Signed out.") }) { Text("LOG OUT", color = Color(0xFFFF8A8A)) }
                        }
                    }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                                Text("AVAILABLE BALANCE", color = Color.LightGray, fontSize = 11.sp, letterSpacing = 2.sp)
                                Text("Rs. " + String.format("%,.2f", p?.optDouble("balance", 0.0) ?: 0.0), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                                Text(p?.optString("full_name", "Wallet user") ?: "Loading wallet…", color = Mint)
                                Text("Account: " + (p?.optString("username")?.takeIf { !it.isNullOrBlank() } ?: "Member"), color = Color.Gray, fontSize = 11.sp)
                            }
                        }
                    }
                    item { Text("REQUEST MONEY", color = Mint, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Column(Modifier.padding(16.dp)) {
                                Field(amount, { amount = it }, "Amount (PKR)", KeyboardType.Decimal)
                                var selected by remember { mutableStateOf("deposit") }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(selected == "deposit", { selected = "deposit" }, label = { Text("Deposit") })
                                    Spacer(Modifier.width(8.dp))
                                    FilterChip(selected == "withdrawal", { selected = "withdrawal" }, label = { Text("Withdrawal") })
                                }
                                Field(method, { method = it }, "Payment method")
                                Field(destination, { destination = it }, "Account / wallet details")
                                ButtonWide("SUBMIT ${selected.uppercase()} REQUEST", busy) {
                                    val value = amount.toDoubleOrNull()
                                    if (value == null || value <= 0 || destination.isBlank()) report("Enter a valid amount and payment destination.", true)
                                    else scope.launch {
                                        busy = true
                                        try { WalletApi.createRequest(selected, value, method, destination); amount=""; destination=""; report("Request saved successfully. Admin review is pending."); }
                                        catch(e:Exception){ report(e.message ?: "Request could not be saved.", true) }
                                        busy = false
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("RECENT TRANSACTIONS", color = Mint, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            TextButton(onClick = { loadWallet() }) { Text("REFRESH", color = Purple) }
                        }
                    }
                    if (history.isEmpty()) item { Text("No transactions yet.", color = Color.Gray) }
                    items(history) { tx ->
                        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column { Text(tx.optString("type").uppercase(), color = Color.White, fontWeight = FontWeight.Bold); Text(tx.optString("status"), color = Color.Gray, fontSize = 11.sp) }
                                Text("Rs. " + String.format("%,.2f", tx.optDouble("amount")), color = Mint, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (message.isNotBlank()) item { Text(message, color = if (isError) Color(0xFFFF8A8A) else Mint, fontSize = 12.sp) }
                    item { Text("Your wallet information is synced with Supabase.", color = Color.Gray, fontSize = 10.sp) }
                }
            }
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, keyboard: KeyboardType = KeyboardType.Text, secret: Boolean = false) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth().padding(vertical = 5.dp), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)
}
@Composable
private fun ButtonWide(text: String, busy: Boolean, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint), shape = RoundedCornerShape(13.dp)) {
        Text(if (busy) "PLEASE WAIT…" else text, color = Ink, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}
