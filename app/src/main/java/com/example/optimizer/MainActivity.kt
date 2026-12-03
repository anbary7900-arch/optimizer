package com.example.optimizer

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : ComponentActivity() {
    private var tick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    App(tick)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        tick++
    }
}

// ---------- ابزارهای کمکی ----------

fun fmtBytes(b: Long): String {
    val gb = 1024.0 * 1024 * 1024
    val mb = 1024.0 * 1024
    return when {
        b >= gb -> String.format(Locale.US, "%.2f GB", b / gb)
        b >= mb -> String.format(Locale.US, "%.1f MB", b / mb)
        else -> String.format(Locale.US, "%d KB", b / 1024)
    }
}

fun Context.openSettings(action: String, fallback: String = Settings.ACTION_SETTINGS) {
    try {
        startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        try {
            startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }
}

@Suppress("DEPRECATION")
fun hasUsageAccess(ctx: Context): Boolean {
    val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = ops.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName
    )
    return mode == AppOpsManager.MODE_ALLOWED
}

// ---------- صفحه‌ی اصلی اپ ----------

@Composable
fun App(tick: Int) {
    var tab by remember { mutableIntStateOf(0) }
    val titles = listOf("خانه", "پاک‌سازی", "برنامه‌ها", "باتری")
    val marks = listOf("🏠", "🧹", "📦", "🔋")

    Scaffold(
        bottomBar = {
            NavigationBar {
                titles.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(marks[i], fontSize = 20.sp) },
                        label = { Text(t) }
                    )
                }
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> HomeScreen(tick)
                1 -> CleanScreen(tick)
                2 -> AppsScreen(tick)
                else -> BatteryScreen(tick)
            }
        }
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Column(Modifier.padding(top = 8.dp)) { content() }
        }
    }
}

@Composable
fun Bar(label: String, used: Long, total: Long) {
    val frac = if (total > 0) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label)
            Text("${fmtBytes(used)} از ${fmtBytes(total)}")
        }
        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

// ---------- خانه ----------

@Composable
fun HomeScreen(tick: Int) {
    val ctx = LocalContext.current
    val stat = StatFs(Environment.getDataDirectory().path)
    val total = stat.totalBytes
    val free = stat.availableBytes
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mi = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mi)
    val ramUsed = mi.totalMem - mi.availMem

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("بهینه‌ساز گوشی", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("وضعیت لحظه‌ای دستگاه (به‌روزرسانی هنگام ورود به اپ)", fontSize = 12.sp)
        Section("حافظه‌ی داخلی") { Bar("فضای پرشده", total - free, total) }
        Section("رم") {
            Bar("رم در حال استفاده", ramUsed, mi.totalMem)
            if (mi.lowMemory) Text("⚠ رم دستگاه کم است")
        }
        Section("توصیه‌ها") {
            val freePct = free * 100 / total
            if (freePct < 15) Text("• حافظه کمتر از ۱۵٪ خالی است؛ به بخش «پاک‌سازی» و «برنامه‌ها» بروید.")
            else Text("• حافظه وضعیت خوبی دارد.")
            Text("• بستن مداوم برنامه‌ها از حافظه‌ی رم فایده ندارد و باتری بیشتری مصرف می‌کند؛ اندروید خودش رم را مدیریت می‌کند.")
            Text("• گوشی را هر چند روز یک‌بار ریستارت کنید.")
        }
    }
}

// ---------- پاک‌سازی ----------

@Composable
fun CleanScreen(tick: Int) {
    val ctx = LocalContext.current
    var cacheSize by remember { mutableStateOf(0L) }
    var msg by remember { mutableStateOf("") }

    fun folderSize(f: java.io.File?): Long =
        if (f == null || !f.exists()) 0L
        else if (f.isFile) f.length()
        else (f.listFiles() ?: emptyArray()).sumOf { folderSize(it) }

    LaunchedEffect(tick, msg) {
        cacheSize = withContext(Dispatchers.IO) {
            folderSize(ctx.cacheDir) + folderSize(ctx.externalCacheDir)
        }
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("پاک‌سازی", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Section("کش خود این برنامه") {
            Text("حجم: ${fmtBytes(cacheSize)}")
            Button(onClick = {
                ctx.cacheDir.deleteRecursively()
                ctx.externalCacheDir?.deleteRecursively()
                msg = "کش پاک شد"
            }, modifier = Modifier.padding(top = 8.dp)) { Text("پاک‌کردن کش") }
            if (msg.isNotEmpty()) Text(msg)
        }
        Section("آزادسازی فضا (ابزار خود اندروید)") {
            Text("اندروید اجازه نمی‌دهد برنامه‌ها کش برنامه‌های دیگر را مستقیم پاک کنند. این دکمه‌ها شما را به صفحه‌های امن خود سیستم می‌برند.")
            Button(onClick = {
                ctx.openSettings(StorageManager.ACTION_MANAGE_STORAGE, Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("آزادسازی فضا") }
            OutlinedButton(onClick = {
                ctx.openSettings(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
            }, modifier = Modifier.fillMaxWidth()) { Text("جزئیات حافظه (فایل‌ها، تصاویر، ...)") }
            OutlinedButton(onClick = {
                ctx.openSettings(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)
            }, modifier = Modifier.fillMaxWidth()) { Text("لیست همه‌ی برنامه‌ها (پاک‌کردن کش هر برنامه)") }
        }
    }
}

// ---------- برنامه‌ها ----------

data class AppRow(val name: String, val pkg: String, val size: Long, val lastUsed: Long)

@Composable
fun AppsScreen(tick: Int) {
    val ctx = LocalContext.current
    val allowed = remember(tick) { hasUsageAccess(ctx) }
    var apps by remember { mutableStateOf<List<AppRow>>(emptyList()) }
    var sortBySize by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }

    LaunchedEffect(tick, allowed) {
        if (!allowed) return@LaunchedEffect
        loading = true
        apps = withContext(Dispatchers.IO) { loadApps(ctx) }
        loading = false
    }

    Column(Modifier.padding(16.dp)) {
        Text("مدیریت برنامه‌ها", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        if (!allowed) {
            Section("نیاز به دسترسی") {
                Text("برای دیدن حجم و آخرین زمان استفاده‌ی برنامه‌ها، باید «دسترسی به اطلاعات استفاده» را برای این برنامه روشن کنید.")
                Button(onClick = { ctx.openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) },
                    modifier = Modifier.padding(top = 8.dp)) { Text("باز کردن تنظیمات دسترسی") }
            }
            return@Column
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            if (sortBySize) Button(onClick = {}) { Text("مرتب‌سازی: حجم") }
            else OutlinedButton(onClick = { sortBySize = true }) { Text("مرتب‌سازی: حجم") }
            if (!sortBySize) Button(onClick = {}) { Text("کم‌استفاده‌ترین") }
            else OutlinedButton(onClick = { sortBySize = false }) { Text("کم‌استفاده‌ترین") }
        }
        if (loading) Text("در حال بارگذاری...")
        val sorted = if (sortBySize) apps.sortedByDescending { it.size } else apps.sortedBy { it.lastUsed }
        LazyColumn {
            items(sorted, key = { it.pkg }) { a ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontWeight = FontWeight.Bold)
                            Text("حجم: ${fmtBytes(a.size)}", fontSize = 13.sp)
                            Text(lastUsedText(a.lastUsed), fontSize = 13.sp)
                        }
                        OutlinedButton(onClick = {
                            ctx.startActivity(
                                Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }) { Text("حذف") }
                    }
                }
            }
        }
    }
}

fun lastUsedText(t: Long): String {
    if (t <= 0L) return "آخرین استفاده: بیش از ۹۰ روز پیش / نامشخص"
    val days = (System.currentTimeMillis() - t) / (24L * 3600 * 1000)
    return if (days <= 0) "آخرین استفاده: امروز" else "آخرین استفاده: $days روز پیش"
}

fun loadApps(ctx: Context): List<AppRow> {
    val pm = ctx.packageManager
    val sm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
    val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val now = System.currentTimeMillis()
    val usage = HashMap<String, Long>()
    usm.queryUsageStats(UsageStatsManager.INTERVAL_BEST, now - 90L * 24 * 3600 * 1000, now)
        ?.forEach { u ->
            val old = usage[u.packageName] ?: 0L
            if (u.lastTimeUsed > old) usage[u.packageName] = u.lastTimeUsed
        }
    val result = ArrayList<AppRow>()
    for (info in pm.getInstalledApplications(0)) {
        val isSystem = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        if (isSystem || info.packageName == ctx.packageName) continue
        val size = try {
            val s = sm.queryStatsForPackage(StorageManager.UUID_DEFAULT, info.packageName, Process.myUserHandle())
            s.appBytes + s.dataBytes + s.cacheBytes
        } catch (e: Exception) {
            0L
        }
        result.add(
            AppRow(
                pm.getApplicationLabel(info).toString(),
                info.packageName,
                size,
                usage[info.packageName] ?: 0L
            )
        )
    }
    return result
}

// ---------- باتری ----------

@Composable
fun BatteryScreen(tick: Int) {
    val ctx = LocalContext.current
    val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
    val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
    val volt = (i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000.0
    val status = when (i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "در حال شارژ"
        BatteryManager.BATTERY_STATUS_FULL -> "پر"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "در حال مصرف"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "شارژ نمی‌شود"
        else -> "نامشخص"
    }
    val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "سالم"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "داغ‌شده"
        BatteryManager.BATTERY_HEALTH_DEAD -> "خراب"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "ولتاژ زیاد"
        BatteryManager.BATTERY_HEALTH_COLD -> "سرد"
        else -> "نامشخص"
    }

    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
        Text("باتری", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Section("وضعیت") {
            Text("شارژ: $pct٪")
            LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
            Text("وضعیت: $status")
            Text("سلامت: $health")
            Text("دما: ${String.format(Locale.US, "%.1f", temp)} °C")
            Text("ولتاژ: ${String.format(Locale.US, "%.2f", volt)} V")
            if (temp >= 40) Text("⚠ دمای باتری بالاست؛ گوشی را از نور مستقیم و شارژ دور کنید.")
        }
        Section("صرفه‌جویی") {
            Button(onClick = { ctx.openSettings(Settings.ACTION_BATTERY_SAVER_SETTINGS) },
                modifier = Modifier.fillMaxWidth()) { Text("حالت صرفه‌جویی باتری") }
            OutlinedButton(onClick = { ctx.openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) },
                modifier = Modifier.fillMaxWidth()) { Text("بهینه‌سازی باتری برنامه‌ها") }
            OutlinedButton(onClick = { ctx.openSettings(Settings.ACTION_DISPLAY_SETTINGS) },
                modifier = Modifier.fillMaxWidth()) { Text("روشنایی و زمان خاموشی صفحه") }
            OutlinedButton(onClick = { ctx.openSettings(Settings.ACTION_DATA_ROAMING_SETTINGS) },
                modifier = Modifier.fillMaxWidth()) { Text("تنظیمات شبکه و داده") }
        }
    }
}
