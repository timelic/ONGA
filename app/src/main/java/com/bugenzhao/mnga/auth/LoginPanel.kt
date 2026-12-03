package com.bugenzhao.mnga.auth

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Button
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.bugenzhao.mnga.protos.datamodel.DataModel.AuthInfo
import com.google.protobuf.InvalidProtocolBufferException

@Composable
fun LoginPanel(onSession: (AuthInfo) -> Unit, onCancel: () -> Unit, checking: Boolean, error: String?) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val bytes = result.data?.getByteArrayExtra(NgaLoginActivity.SESSION)
        if (result.resultCode == Activity.RESULT_OK && bytes != null) {
            try {
                onSession(AuthInfo.parseFrom(bytes))
            } catch (_: InvalidProtocolBufferException) {
                onCancel()
            }
        } else {
            onCancel()
        }
    }
    val open = { launcher.launch(Intent(context, NgaLoginActivity::class.java)) }
    LaunchedEffect(Unit) {
        if (!checking && error == null) open()
    }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (checking) {
            CircularProgressIndicator()
            Text("正在验证 NGA 登录态…")
        } else {
            if (error != null) Text(error)
            Button(onClick = open) { Text("打开 NGA 官方登录") }
            OutlinedButton(onClick = onCancel) { Text("取消") }
        }
    }
}
