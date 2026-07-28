package vn.manhquansolar.cloud

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val BG = 0xFF0B0D0E.toInt()
private const val SURFACE = 0xFF181A1B.toInt()
private const val SURFACE_2 = 0xFF242627.toInt()
private const val WHITE = 0xFFF4F5F5.toInt()
private const val MUTED = 0xFFA7AAAC.toInt()
private const val GREEN = 0xFF15BE8A.toInt()
private const val ORANGE = 0xFFFF9914.toInt()
private const val BLUE = 0xFF1E9CF0.toInt()
private const val PURPLE = 0xFFB322D0.toInt()
private const val RED = 0xFFF05252.toInt()

class MainActivity : Activity() {
    private lateinit var content: FrameLayout
    private lateinit var statusDot: TextView
    private lateinit var headerTitle: TextView
    private lateinit var headerSubtitle: TextView
    private lateinit var client: MqSolarCloudClient
    private var tokenInput: EditText? = null
    private var deviceInput: EditText? = null
    private var connectionMessage: TextView? = null
    private var connectButton: Button? = null
    private var connectionState = TrangThaiKetNoi(false, "Chưa kết nối", 0, 0)
    private var currentTab = 0
    private val latest = linkedMapOf<String, JSONObject>()
    private val subscribedDeviceIds = linkedSetOf<String>()
    private val powerHistory = mutableListOf<Float>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss • dd/MM/yyyy", Locale("vi", "VN"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = MqSolarCloudClient(::onConnection, ::onSubscribedDevices, ::onData)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        buildShell()
    }

    override fun onDestroy() { client.dung(); super.onDestroy() }

    private fun buildShell() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }
        root.addView(header())
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bottomNavigation())
        setContentView(root)
        showTab(0)
    }

    private fun header() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(18), dp(14), dp(18), dp(14)); setBackgroundColor(SURFACE)
        addView(label("‹", 42f, WHITE, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(dp(52), dp(58)))
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                headerTitle = label("Mạnh Quân Solar", 24f, WHITE, true); addView(headerTitle)
                statusDot = label("  ◌", 12f, MUTED, false); addView(statusDot)
            })
            headerSubtitle = label("Chưa có thiết bị kết nối", 14f, MUTED, false); addView(headerSubtitle)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        addView(iconButton("✎") { showTab(3) })
        addView(iconButton("⚙") { showTab(3) }.apply { (layoutParams as? LinearLayout.LayoutParams)?.setMargins(dp(10),0,0,0) })
    }

    private fun bottomNavigation() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; setPadding(dp(8), dp(8), dp(8), dp(8)); setBackgroundColor(SURFACE)
        val items = listOf("⌂\nTổng quan", "⌁\nThống kê", "▣\nThiết bị", "⚙\nCài đặt")
        items.forEachIndexed { index, text ->
            addView(label(text, 12f, if (index == 0) GREEN else MUTED, index == 0).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(5), 0, dp(5)); tag = index
                setOnClickListener { showTab(index) }
            }, LinearLayout.LayoutParams(0, dp(58), 1f))
        }
    }

    private fun showTab(index: Int) {
        currentTab = index; content.removeAllViews()
        val view = when (index) { 0 -> dashboard(); 1 -> statistics(); 2 -> devices(); else -> settings() }
        content.addView(view)
        val nav = (content.parent as LinearLayout).getChildAt(2) as LinearLayout
        repeat(nav.childCount) { i -> (nav.getChildAt(i) as TextView).apply { setTextColor(if (i == index) GREEN else MUTED); typeface = if (i == index) Typeface.DEFAULT_BOLD else Typeface.DEFAULT } }
    }

    private fun page(): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(22)) }
    private fun scroll(body: LinearLayout) = ScrollView(this).apply { isFillViewport = true; addView(body) }

    private fun dashboard(): View = scroll(page().apply {
        val payload = latest.values.firstOrNull()?.let { it.optJSONObject("payload") ?: it }
        if (payload == null) {
            val dangKy = subscribedDeviceIds.joinToString()
            addView(title("LUỒNG NĂNG LƯỢNG", if (connectionState.dangKetNoi) "●  Cloud đã kết nối" else "◌  Chưa kết nối"))
            addView(emptyState(
                "⌁",
                if (dangKy.isEmpty()) "Chưa có dữ liệu thiết bị" else "Đang chờ thiết bị gửi dữ liệu",
                if (dangKy.isEmpty()) "Vào Cài đặt để kết nối Cloud bằng API Token và Device ID."
                else "Đã đăng ký thật: $dangKy. Cloud đã kết nối nhưng thiết bị chưa phát bản tin đo; hãy kiểm tra thiết bị có online hay không.",
            ))
            addView(sectionGap())
            addView(actionCard("⚙", "Kết nối thiết bị", "Nhập API Token và Device ID") { showTab(3) })
            return@apply
        }
        val solarPower = payload.number("output_power", "charge_power")
        val gridPower = payload.number("limmiter_power", "grid_power")
        val acVoltage = payload.number("ac_voltage")
        val dcVoltage = payload.number("dc_voltage", "pv_voltage")
        val todaySolar = payload.number("energy_today", "today_kwh")
        val todayGrid = payload.number("limmiter_today", "grid_today")
        val consumption = solarPower + gridPower
        addView(title("LUỒNG NĂNG LƯỢNG", if (payload == null) "◌  Chờ kết nối" else "●  Dữ liệu trực tiếp"))
        addView(card().apply {
            addView(label("☀  SOLAR", 15f, MUTED, true).center())
            addView(metric("▱", formatPower(solarPower), "${formatNumber(dcVoltage)} V", ORANGE))
            addView(label("          │\n⚡ LƯỚI ĐIỆN ─────  INV  ${formatPower(solarPower)}  ───── NHÀ ⌂", 17f, WHITE, true).apply { gravity = Gravity.CENTER; setTextColor(BLUE); setPadding(0, dp(18), 0, dp(8)) })
            addView(label("${formatPower(gridPower)} • ${formatNumber(acVoltage)} V                         ${formatPower(consumption)}", 13f, MUTED, false).center())
        })
        addView(sectionGap())
        addView(card().apply {
            addView(label("HÔM NAY", 16f, MUTED, true))
            addView(metricsRow(listOf(Triple("Bù lưới", "${formatNumber(todayGrid)} kWh", RED), Triple("Hòa lưới", "${formatNumber(todaySolar)} kWh", GREEN), Triple("Tiêu thụ", "${formatNumber(todayGrid + todaySolar)} kWh", PURPLE))))
        })
        addView(sectionGap()); addView(actionCard("↗", "Thống kê", "Theo dõi hiệu suất thiết bị") { showTab(1) })
    })

    private fun statistics(): View = scroll(page().apply {
        addView(actionCard("↗", "Thống kê", "Theo dõi hiệu suất thiết bị") {})
        val payload = latest.values.firstOrNull()?.let { it.optJSONObject("payload") ?: it }
        if (payload == null) {
            addView(sectionGap())
            addView(emptyState("⌁", "Chưa có dữ liệu thống kê", "Biểu đồ chỉ xuất hiện sau khi nhận số liệu thật từ thiết bị đang kết nối."))
            return@apply
        }
        addView(tabs(listOf("Live", "Hôm nay", "6h", "12h", "24h", "48h"), 2))
        addView(card().apply {
            addView(chips(listOf("⚡ Công suất", "☀ Nguồn DC", "♧ Lưới điện", "♨ Nhiệt độ")))
            if (powerHistory.size > 1) {
                addView(EnergyChartView(this@MainActivity, powerHistory.toList()), LinearLayout.LayoutParams(-1, dp(300)))
            } else {
                addView(label("Đang thu thập thêm điểm dữ liệu để vẽ biểu đồ…", 14f, MUTED, false).center().apply { setPadding(0, dp(60), 0, dp(60)) })
            }
            addView(label("Công suất hiện tại: ${formatPower(payload.number("output_power", "charge_power"))}", 14f, GREEN, true).center())
        })
        addView(sectionGap()); addView(actionCard("▥", "Sản xuất điện", "Sản xuất vs Tiêu thụ") {})
        addView(card().apply {
            addView(metricsRow(listOf(
                Triple("☀ Hòa lưới", "${formatNumber(payload.number("energy_today", "today_kwh"))} kWh", ORANGE),
                Triple("♧ Lấy lưới", "${formatNumber(payload.number("limmiter_today", "grid_today"))} kWh", BLUE),
            )))
        })
    })

    private fun devices(): View = scroll(page().apply {
        val tongSo = (subscribedDeviceIds + latest.keys).size
        addView(title("THIẾT BỊ CỦA BẠN", "$tongSo thiết bị đã đăng ký"))
        if (tongSo == 0) addView(emptyState("▣", "Chưa có thiết bị", "Vào Cài đặt để đăng ký Device ID với Cloud."))
        subscribedDeviceIds.filterNot { it in latest }.forEach { id ->
            addView(pendingDeviceCard(id))
        }
        latest.forEach { (id, json) ->
            val p = json.optJSONObject("payload") ?: json
            addView(deviceCard(id, if (p.has("pv_voltage")) "Sạc MPPT" else "Inverter hòa lưới", "${p.optDouble("output_power", 0.0).toInt()} W  •  ${p.optDouble("ac_voltage", 0.0)} V", GREEN))
        }
        addView(sectionGap()); addView(actionCard("＋", "Thêm thiết bị", "Kết nối bằng API Token và Device ID") { showTab(3) })
    })

    private fun settings(): View = scroll(page().apply {
        addView(title("CÀI ĐẶT KẾT NỐI", "Cloud Mạnh Quân Solar"))
        addView(card().apply {
            addView(label("API Token", 14f, MUTED, true)); tokenInput = field("Dán API token", true); addView(tokenInput)
            addView(label("Device ID", 14f, MUTED, true).apply { setPadding(0, dp(18), 0, 0) }); deviceInput = field("VD: 13086648, 13086649", false); addView(deviceInput)
            val prefs = getPreferences(MODE_PRIVATE); tokenInput?.setText(prefs.getString("token", "")); deviceInput?.setText(prefs.getString("thietBi", ""))
            connectionMessage = label("Chưa kết nối. Nhập thông tin rồi nhấn Kết nối Cloud.", 13f, MUTED, false).apply {
                setPadding(0, dp(16), 0, 0)
            }
            addView(connectionMessage)
            connectButton = Button(this@MainActivity).apply {
                text = "KẾT NỐI CLOUD"
                isAllCaps = false
                isClickable = true
                isFocusable = true
                setTextColor(Color.WHITE)
                setBackgroundColor(GREEN)
                setOnClickListener { connect() }
            }
            addView(connectButton, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(18) })
            addView(Button(this@MainActivity).apply { text = "NGẮT KẾT NỐI"; setTextColor(RED); setBackgroundColor(SURFACE_2); setOnClickListener { disconnect() } }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) })
        })
        addView(sectionGap()); addView(actionCard("↻", "Cập nhật tự động", "WebSocket • Tự kết nối lại") {})
        renderConnectionState(connectionState)
    })

    private fun connect() {
        val token = tokenInput?.text?.toString()?.trim().orEmpty()
        val ids = deviceInput?.text?.toString()?.trim().orEmpty()
        when {
            token.isBlank() -> {
                tokenInput?.error = "Vui lòng nhập API Token"
                tokenInput?.requestFocus()
                showMessage("Thiếu API Token")
                return
            }
            ids.split(',').none { it.trim().isNotEmpty() } -> {
                deviceInput?.error = "Vui lòng nhập ít nhất một Device ID"
                deviceInput?.requestFocus()
                showMessage("Thiếu Device ID")
                return
            }
        }
        tokenInput?.error = null
        deviceInput?.error = null
        latest.clear()
        powerHistory.clear()
        getPreferences(MODE_PRIVATE).edit().putString("token", token).putString("thietBi", ids).apply()
        connectionMessage?.apply { text = "Đang mở kết nối an toàn tới Cloud…"; setTextColor(ORANGE) }
        connectButton?.apply { isEnabled = false; text = "ĐANG KẾT NỐI…" }
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(deviceInput?.windowToken, 0)
        client.ketNoi(token, ids)
    }

    private fun disconnect() {
        client.dung()
        latest.clear()
        powerHistory.clear()
        subscribedDeviceIds.clear()
        headerTitle.text = "Mạnh Quân Solar"
        headerSubtitle.text = "Chưa có thiết bị kết nối"
        if (currentTab != 3) showTab(currentTab)
    }

    private fun onConnection(state: TrangThaiKetNoi) = runOnUiThread {
        connectionState = state
        statusDot.setTextColor(if (state.dangKetNoi) GREEN else ORANGE)
        statusDot.text = if (state.dangKetNoi) "  ●" else "  ◌"
        renderConnectionState(state)
    }

    private fun renderConnectionState(state: TrangThaiKetNoi) {
        connectionMessage?.apply {
            text = buildString {
                append(state.thongDiep)
                if (state.lanKetNoiLai > 0) append("\nLần thử lại: ${state.lanKetNoiLai}")
                if (state.lanCapNhatCuoi > 0) append("\nCập nhật: ${timeFormat.format(Date(state.lanCapNhatCuoi))}")
            }
            setTextColor(if (state.dangKetNoi) GREEN else ORANGE)
        }
        connectButton?.apply {
            isEnabled = true
            text = if (state.dangKetNoi) "KẾT NỐI LẠI" else "KẾT NỐI CLOUD"
        }
    }

    private fun onSubscribedDevices(deviceIds: List<String>) = runOnUiThread {
        if (deviceIds.isNotEmpty()) {
            subscribedDeviceIds.clear()
            subscribedDeviceIds.addAll(deviceIds)
            connectionMessage?.text = "Đã đăng ký ${deviceIds.size} thiết bị: ${deviceIds.joinToString()}"
            headerSubtitle.text = "Đã đăng ký: ${deviceIds.joinToString()} • chờ dữ liệu"
            if (currentTab in 0..2) showTab(currentTab)
        }
    }

    private fun showMessage(message: String) {
        connectionMessage?.apply { text = message; setTextColor(RED) }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun JSONObject?.number(vararg keys: String): Double {
        if (this == null) return 0.0
        keys.forEach { key -> if (has(key) && !isNull(key)) return optDouble(key, 0.0) }
        return 0.0
    }

    private fun formatPower(value: Double) = "${value.toInt()} W"
    private fun formatNumber(value: Double) = String.format(Locale.US, "%.2f", value)

    private fun onData(id: String, data: JSONObject) = runOnUiThread {
        latest[id] = data
        val payload = data.optJSONObject("payload") ?: data
        powerHistory.add(payload.number("output_power", "charge_power").toFloat())
        if (powerHistory.size > 48) powerHistory.removeAt(0)
        headerTitle.text = if (payload.has("pv_voltage")) "Sạc MPPT" else "Hoà Lưới"
        headerSubtitle.text = "$id  |  Dữ liệu Cloud trực tiếp"
        if (currentTab in 0..2) showTab(currentTab)
    }

    private fun title(main: String, sub: String) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), dp(14))
        addView(label(main, 19f, WHITE, true), LinearLayout.LayoutParams(0, -2, 1f)); addView(label(sub, 13f, GREEN, true))
    }

    private fun card() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18)); setBackgroundColor(SURFACE) }
    private fun metric(icon: String, value: String, detail: String, color: Int) = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; addView(label(icon, 36f, color, false)); addView(label(value, 24f, WHITE, true)); addView(label(detail, 13f, MUTED, false)) }
    private fun metricsRow(items: List<Triple<String,String,Int>>) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        items.forEach { item -> addView(LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(4), dp(12), dp(4), dp(12)); setBackgroundColor(SURFACE_2); addView(label(item.first, 13f, item.third, true).center()); addView(label(item.second, 17f, WHITE, true).center()) }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) }) }
    }
    private fun actionCard(icon: String, name: String, subtitle: String, click: () -> Unit) = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(18), dp(16), dp(18)); setBackgroundColor(SURFACE); addView(label(icon, 28f, BLUE, true).center(), LinearLayout.LayoutParams(dp(60), dp(60))); addView(LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL; addView(label(name, 20f, WHITE, true)); addView(label(subtitle, 14f, MUTED, false)) }, LinearLayout.LayoutParams(0, -2, 1f)); setOnClickListener { click() } }
    private fun emptyState(icon: String, heading: String, detail: String) = card().apply { gravity = Gravity.CENTER; setPadding(dp(24), dp(48), dp(24), dp(48)); addView(label(icon, 40f, MUTED, false).center()); addView(label(heading, 20f, WHITE, true).center().apply { setPadding(0,dp(12),0,dp(8)) }); addView(label(detail, 14f, MUTED, false).center()) }
    private fun deviceCard(id: String, type: String, detail: String, color: Int) = card().apply { val lp = LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(12); layoutParams=lp; addView(label("●  ONLINE", 12f, color, true)); addView(label(id, 20f, WHITE, true)); addView(label(type, 14f, MUTED, false)); addView(label(detail, 16f, color, true).apply { setPadding(0,dp(12),0,0) }) }
    private fun pendingDeviceCard(id: String) = card().apply { val lp=LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(12); layoutParams=lp; addView(label("◌  ĐÃ ĐĂNG KÝ CLOUD",12f,ORANGE,true)); addView(label(id,20f,WHITE,true)); addView(label("Chưa nhận bản tin đo từ thiết bị",14f,MUTED,false)); addView(label("Kiểm tra nguồn điện và kết nối Internet của thiết bị",13f,ORANGE,false).apply { setPadding(0,dp(12),0,0) }) }
    private fun tabs(items: List<String>, selected: Int) = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(12), 0, dp(12)); items.forEachIndexed { i, s -> addView(label(s, 13f, if(i==selected) GREEN else MUTED, i==selected).apply { gravity=Gravity.CENTER; setPadding(dp(6),dp(12),dp(6),dp(12)); setBackgroundColor(if(i==selected) SURFACE else SURFACE_2) }, LinearLayout.LayoutParams(0,-2,1f)) } }
    private fun chips(items: List<String>) = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled=false; addView(LinearLayout(this@MainActivity).apply { items.forEachIndexed { i,s -> addView(label(s,14f,if(i==0) Color.BLACK else MUTED,true).apply { gravity=Gravity.CENTER; setPadding(dp(16),dp(12),dp(16),dp(12)); setBackgroundColor(if(i==0) WHITE else SURFACE_2) }, LinearLayout.LayoutParams(-2,-2).apply { rightMargin=dp(8) }) } }) }
    private fun field(hintText: String, secret: Boolean) = EditText(this).apply { hint=hintText; setHintTextColor(0xFF686B6D.toInt()); setTextColor(WHITE); textSize=15f; setPadding(dp(14),0,dp(14),0); setBackgroundColor(SURFACE_2); inputType=if(secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT; layoutParams=LinearLayout.LayoutParams(-1,dp(52)) }
    private fun iconButton(text: String, click: () -> Unit) = label(text, 25f, WHITE, false).apply { gravity=Gravity.CENTER; setBackgroundColor(SURFACE_2); layoutParams=LinearLayout.LayoutParams(dp(52),dp(52)); setOnClickListener{click()} }
    private fun label(text: String, size: Float, color: Int, bold: Boolean) = TextView(this).apply { this.text=text; textSize=size; setTextColor(color); typeface=if(bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
    private fun TextView.center() = apply { gravity=Gravity.CENTER }
    private fun sectionGap() = View(this).apply { layoutParams=LinearLayout.LayoutParams(-1,dp(14)) }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

private class EnergyChartView(context: android.content.Context, private val values: List<Float>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labels = Paint(Paint.ANTI_ALIAS_FLAG).apply { color=MUTED; textSize=12*resources.displayMetrics.scaledDensity }
    override fun onDraw(c: Canvas) {
        super.onDraw(c); val l=42f; val r=width-12f; val top=24f; val bottom=height-34f
        paint.strokeWidth=1f; paint.color=0xFF303233.toInt()
        val max = (values.maxOrNull() ?: 1f).coerceAtLeast(1f)
        repeat(5) { i -> val y=top+(bottom-top)*i/4; c.drawLine(l,y,r,y,paint); c.drawText("${(max*(4-i)/4).toInt()} W",2f,y+5,labels) }
        paint.color=ORANGE; paint.style=Paint.Style.STROKE; paint.strokeWidth=4f
        val p=Path(); values.forEachIndexed { i,v -> val x=l+(r-l)*i/(values.size-1).coerceAtLeast(1); val y=bottom-(bottom-top)*(v/max); if(i==0)p.moveTo(x,y) else p.lineTo(x,y) }
        c.drawPath(p,paint); paint.style=Paint.Style.FILL
        c.drawText("Cũ hơn",l,bottom+24,labels); c.drawText("Mới nhất",r-55,bottom+24,labels)
    }
}
