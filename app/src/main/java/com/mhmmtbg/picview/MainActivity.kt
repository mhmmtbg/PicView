package com.mhmmtbg.picview

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mhmmtbg.picview.editor.EditorVm
import com.mhmmtbg.picview.ui.*
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val vm by viewModels<EditorVm>()
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); if (b == null) { (application as App).store.clean(); take(intent) }
        setContent {
            val light = C.light; LaunchedEffect(light) { val s = if (light) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0); enableEdgeToEdge(s, s) }
            AppTheme { Box(Modifier.fillMaxSize().background(C.bg)) {
                if (vm.project == null) HomeScreen(vm) else EditorScreen(vm) {}
                vm.toast?.let { t -> LaunchedEffect(t) { delay(3200); if (vm.toast == t) vm.toast = null }; Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp, 62.dp, 16.dp, 0.dp).clip(RoundedCornerShape(8.dp)).background(C.text).padding(14.dp, 10.dp)) { T(t, color = C.bg) } }
            } }
        }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }
    private fun take(i: Intent?) {
        val u = when (i?.action) { Intent.ACTION_VIEW, Intent.ACTION_EDIT -> i.data; Intent.ACTION_SEND -> @Suppress("DEPRECATION") if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM); else -> null } ?: return
        if (vm.project != null) vm.close { vm.openPhoto(u) } else vm.openPhoto(u)
    }
    override fun onStop() { super.onStop(); if (vm.project != null && vm.busy == null && vm.doc.undo != vm.lastSaved) vm.save() }
    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); if (level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= android.content.ComponentCallbacks2.TRIM_MEMORY_MODERATE) vm.trim() }
}
