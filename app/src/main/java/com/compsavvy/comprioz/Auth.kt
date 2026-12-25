package com.compsavvy.comprioz

import android.content.Context
import android.util.Base64
import android.util.Patterns
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import java.security.SecureRandom
import java.time.*
import java.time.format.*
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object Session { var unlocked by mutableStateOf(false); var leftAt = 0L }

val Brand = Brush.linearGradient(listOf(Color(0xFF08132F), Color(0xFF084BFF)))

private fun hash(password: String, salt: ByteArray): String = Base64.encodeToString(
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256)).encoded, Base64.NO_WRAP)

private fun age(dob: String): Int? = try {
    val d = LocalDate.parse(dob, DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT))
    Period.between(d, LocalDate.now()).years.takeIf { d.isBefore(LocalDate.now()) && it <= 120 }
} catch (e: DateTimeParseException) { null }

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Brand).imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_fg), "ComPrioZ", Modifier.size(112.dp))
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                content()
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None)
}

@Composable
private fun Action(label: String, onClick: () -> Unit) {
    Button(onClick, Modifier.fillMaxWidth().height(52.dp)) { Text(label) }
}

@Composable
fun MainActivity.Gate(shared: String) {
    val p = remember { getSharedPreferences("account", Context.MODE_PRIVATE) }
    var registered by remember { mutableStateOf(p.contains("hash")) }
    var welcome by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var confirmReset by remember { mutableStateOf(false) }
    when {
        !registered -> {
            var name by remember { mutableStateOf("") }
            var phone by remember { mutableStateOf("") }
            var mail by remember { mutableStateOf("") }
            var dob by remember { mutableStateOf("") }
            var again by remember { mutableStateOf("") }
            Panel("Create your account") {
                Field("Full name", name) { name = it }
                Field("Contact number", phone, KeyboardType.Phone) { phone = it }
                Field("Email ID", mail, KeyboardType.Email) { mail = it }
                Field("Date of birth (DD/MM/YYYY)", dob) { dob = it }
                age(dob)?.let { Text("Age: $it years") }
                Field("Password (8 or more characters)", pass, KeyboardType.Password) { pass = it }
                Field("Confirm password", again, KeyboardType.Password) { again = it }
                Text("Your details stay on this phone.")
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
                Action("Register") {
                    error = when {
                        name.isBlank() -> "Enter your name."
                        !phone.trim().matches(Regex("\\+?[0-9 ]{10,15}")) -> "Enter a valid contact number."
                        !Patterns.EMAIL_ADDRESS.matcher(mail.trim()).matches() -> "Enter a valid email ID."
                        age(dob) == null -> "Enter your date of birth as DD/MM/YYYY."
                        pass.length < 8 -> "Use at least 8 characters for the password."
                        pass != again -> "The passwords do not match."
                        else -> ""
                    }
                    if (error.isEmpty()) {
                        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                        p.edit().putString("name", name.trim()).putString("phone", phone.trim()).putString("mail", mail.trim())
                            .putString("dob", dob).putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
                            .putString("hash", hash(pass, salt)).apply()
                        pass = ""; registered = true; welcome = true; Session.unlocked = true
                    }
                }
            }
        }
        !Session.unlocked -> Panel("Log in") {
            Text(p.getString("mail", "")!!)
            Field("Password", pass, KeyboardType.Password) { pass = it }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Action("Log in") {
                val wait = (p.getLong("until", 0) - System.currentTimeMillis()) / 1000
                if (wait > 0) error = "Too many attempts. Try again in $wait seconds."
                else if (hash(pass, Base64.decode(p.getString("salt", ""), Base64.NO_WRAP)) == p.getString("hash", "")) {
                    p.edit().remove("fails").remove("until").apply(); pass = ""; error = ""; Session.unlocked = true
                } else {
                    val fails = p.getInt("fails", 0) + 1
                    p.edit().putInt("fails", fails).putLong("until", if (fails >= 5) System.currentTimeMillis() + 30_000 else 0).apply()
                    error = "Wrong password."
                }
            }
            TextButton({ confirmReset = true }) { Text("Forgot password?") }
            if (confirmReset) AlertDialog(
                onDismissRequest = { confirmReset = false },
                title = { Text("Reset the app?") },
                text = { Text("This permanently erases your account, tasks and XP.") },
                confirmButton = { TextButton({
                    val s = Store(this@Gate)
                    s.load().forEach { schedule(this@Gate, it.copy(done = true)) }
                    s.save(emptyList()); s.xp = 0; p.edit().clear().apply()
                    confirmReset = false; error = ""; pass = ""; registered = false
                }) { Text("Erase and reset") } },
                dismissButton = { TextButton({ confirmReset = false }) { Text("Cancel") } })
        }
        welcome -> Panel("Welcome, ${p.getString("name", "")}!") {
            Text("Your account is ready. Add a task by typing or speaking, and ComPrioZ puts the most important first.")
            Action("Start planning") { welcome = false }
        }
        else -> Home(shared)
    }
}
