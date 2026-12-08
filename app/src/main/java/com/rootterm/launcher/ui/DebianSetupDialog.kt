package com.rootterm.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DebianSetupDialog(
    visible: Boolean,
    isSubmitting: Boolean,
    initialHostname: String = "scara-linux",
    initialUsername: String = "scara",
    onDismiss: () -> Unit,
    onSubmit: (hostname: String, username: String, userPass: String, rootPass: String, defaultAsUser: Boolean) -> Unit
) {
    if (!visible) return

    var hostname by remember(visible, initialHostname) { mutableStateOf(initialHostname.ifBlank { "scara-linux" }) }
    var username by remember(visible, initialUsername) { mutableStateOf(initialUsername.ifBlank { "scara" }) }
    var userPass by remember(visible) { mutableStateOf("") }
    var rootPass by remember(visible) { mutableStateOf("") }
    var defaultAsUser by remember(visible) { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = Color(0xFF0E131A),
        title = {
            Text(
                text = "INITIAL DEBIAN SETUP",
                color = Color(0xFFD70A53),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Blank password: password login is locked and sudo is passwordless. Set a password: sudo asks for it.",
                    color = Color(0xFFB0BEC5),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                SetupField("Hostname", hostname, { hostname = it })
                SetupField("Username", username, { username = it })
                SetupField("User Password", userPass, { userPass = it }, isPassword = true)
                SetupField("Root Password", rootPass, { rootPass = it }, isPassword = true)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { defaultAsUser = !defaultAsUser }
                ) {
                    Checkbox(
                        checked = defaultAsUser,
                        onCheckedChange = { defaultAsUser = it },
                        colors = CheckboxDefaults.colors(checkedColor = Color(0xFF00FF66))
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Start terminal as user (sudo enabled)",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFFD70A53))
                    .clickable(enabled = !isSubmitting) {
                        onSubmit(hostname, username, userPass, rootPass, defaultAsUser)
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isSubmitting) "CONFIGURING..." else "APPLY",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text("Later", color = Color.Gray, fontFamily = FontFamily.Monospace)
            }
        }
    )
}

@Composable
private fun SetupField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    isPassword: Boolean = false
) {
    Column {
        Text(
            text = label,
            color = Color(0xFF00E5FF),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(3.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            cursorBrush = SolidColor(Color(0xFF00FF66)),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = Color.White, fontFamily = FontFamily.Monospace, fontSize = 13.sp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0xFF161C24))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
