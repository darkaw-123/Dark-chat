package com.darkpay.wallet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF090D16)
private val Panel = Color(0xFF151D2B)
private val Mint = Color(0xFF27D6A0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DarkPayScreen() }
    }
}

@Composable
fun DarkPayScreen() {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(42.dp))
            Text("DARK PAY", color = Mint, fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text("YOUR DIGITAL WALLET", color = Color.LightGray, fontSize = 11.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(38.dp))
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(22.dp)).padding(22.dp)) {
                Text(if (isRegister) "Create account" else "Welcome back", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Secure wallet access", color = Color.LightGray, fontSize = 13.sp)
                Spacer(Modifier.height(22.dp))
                OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Mobile number") }, singleLine = true)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true)
                Spacer(Modifier.height(20.dp))
                Button(onClick = { }, Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Mint), shape = RoundedCornerShape(14.dp)) {
                    Text(if (isRegister) "CREATE ACCOUNT" else "LOGIN", color = Ink, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = { isRegister = !isRegister }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (isRegister) "Already registered? Login" else "Create a new account", color = Mint)
                }
            }
            Spacer(Modifier.weight(1f))
            Text("New wallets start at Rs. 0.00", color = Color.LightGray, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
        }
    }
}
