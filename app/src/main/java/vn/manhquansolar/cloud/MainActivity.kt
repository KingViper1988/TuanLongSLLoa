package vn.manhquansolar.cloud

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var tokenNhap: EditText
    private lateinit var thietBiNhap: EditText
    private lateinit var trangThaiChu: TextView
    private lateinit var danhSachThietBi: LinearLayout
    private lateinit var nutKetNoi: Button
    private lateinit var nutNgat: Button
    private lateinit var client: MqSolarCloudClient

    private val dinhDangGio = SimpleDateFormat("HH:mm:ss dd/MM/yyyy", Locale("vi", "VN"))
    private val duLieuMoiNhat = linkedMapOf<String, JSONObject>()
    private var thietBiDangTheoDoi: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        client = MqSolarCloudClient(::capNhatTrangThai, ::capNhatThietBiDangKy, ::capNhatDuLieu)
        taoGiaoDien()
        napCauHinhCu()
    }

    override fun onDestroy() {
        client.dung()
        super.onDestroy()
    }

    private fun taoGiaoDien() {
        val nen = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 36, 32, 36)
            setBackgroundColor(Color.rgb(242, 250, 247))
        }

        nen.addView(TextView(this).apply {
            text = "Mạnh Quân Solar Cloud"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(7, 59, 50))
            gravity = Gravity.CENTER
        })

        nen.addView(TextView(this).apply {
            text = "Theo dõi thiết bị qua cloud, tự giữ kết nối và tự kết nối lại khi bị mất."
            textSize = 15f
            setTextColor(Color.rgb(61, 80, 75))
            setPadding(0, 16, 0, 24)
            gravity = Gravity.CENTER
        })

        tokenNhap = EditText(this).apply {
            hint = "Nhập API token"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        nen.addView(tokenNhap)

        thietBiNhap = EditText(this).apply {
            hint = "Nhập Device ID, cách nhau bằng dấu phẩy"
            inputType = InputType.TYPE_CLASS_TEXT
        }
        nen.addView(thietBiNhap)

        nutKetNoi = Button(this).apply {
            text = "Kết nối cloud"
            setOnClickListener { batDauKetNoi() }
        }
        nen.addView(nutKetNoi)

        nutNgat = Button(this).apply {
            text = "Ngắt kết nối"
            setOnClickListener { client.dung() }
        }
        nen.addView(nutNgat)

        trangThaiChu = TextView(this).apply {
            text = "Chưa kết nối"
            textSize = 16f
            setTextColor(Color.rgb(120, 53, 15))
            setPadding(0, 24, 0, 16)
        }
        nen.addView(trangThaiChu)

        nen.addView(TextView(this).apply {
            text = "Thông tin thiết bị điện mặt trời"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(7, 59, 50))
            setPadding(0, 8, 0, 12)
        })

        danhSachThietBi = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        nen.addView(danhSachThietBi)
        hienThiTrangThaiCho(emptyList())

        val cuon = ScrollView(this)
        cuon.addView(nen)
        setContentView(cuon)
    }

    private fun batDauKetNoi() {
        val token = tokenNhap.text.toString()
        val thietBi = thietBiNhap.text.toString()
        getPreferences(MODE_PRIVATE).edit()
            .putString("token", token)
            .putString("thietBi", thietBi)
            .apply()
        duLieuMoiNhat.clear()
        thietBiDangTheoDoi = thietBi.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        hienThiTrangThaiCho(thietBiDangTheoDoi)
        client.ketNoi(token, thietBi)
    }

    private fun napCauHinhCu() {
        val luu = getPreferences(MODE_PRIVATE)
        tokenNhap.setText(luu.getString("token", ""))
        thietBiNhap.setText(luu.getString("thietBi", ""))
    }

    private fun capNhatTrangThai(trangThai: TrangThaiKetNoi) {
        val mau = if (trangThai.dangKetNoi) Color.rgb(21, 128, 61) else Color.rgb(180, 83, 9)
        trangThaiChu.setTextColor(mau)
        val capNhatCuoi = if (trangThai.lanCapNhatCuoi > 0) {
            "\nCập nhật cuối: ${dinhDangGio.format(Date(trangThai.lanCapNhatCuoi))}"
        } else ""
        trangThaiChu.text = "Trạng thái: ${trangThai.thongDiep}\nSố lần thử kết nối lại: ${trangThai.lanKetNoiLai}$capNhatCuoi"
    }

    private fun capNhatThietBiDangKy(deviceIds: List<String>) {
        if (deviceIds.isNotEmpty()) thietBiDangTheoDoi = deviceIds
        hienThiTrangThaiCho(thietBiDangTheoDoi)
    }

    private fun capNhatDuLieu(deviceId: String, duLieu: JSONObject) {
        duLieuMoiNhat[deviceId] = duLieu
        if (deviceId !in thietBiDangTheoDoi) thietBiDangTheoDoi = thietBiDangTheoDoi + deviceId
        hienThiTrangThaiCho(thietBiDangTheoDoi)
    }

    private fun hienThiTrangThaiCho(deviceIds: List<String>) {
        danhSachThietBi.removeAllViews()
        if (deviceIds.isEmpty()) {
            danhSachThietBi.addView(taoTheThongTin("Chưa có thiết bị", "Nhập đúng Device ID rồi bấm Kết nối cloud để bắt đầu theo dõi."))
            return
        }

        deviceIds.forEach { deviceId ->
            val duLieu = duLieuMoiNhat[deviceId]
            val noiDung = if (duLieu == null) {
                "Đã đăng ký theo dõi. Đang chờ cloud gửi dữ liệu đo thực tế.\nNếu chờ lâu, hãy kiểm tra Device ID, trạng thái online của thiết bị và quyền token."
            } else {
                taoNoiDungThietBi(deviceId, duLieu)
            }
            danhSachThietBi.addView(taoTheThongTin("Thiết bị: $deviceId", noiDung))
        }
    }

    private fun taoNoiDungThietBi(deviceId: String, duLieu: JSONObject): String {
        val payload = duLieu.optJSONObject("payload") ?: duLieu
        val loai = xacDinhLoaiThietBi(duLieu, payload)
        return buildString {
            appendLine("Loại thiết bị: $loai")
            appendLine("Thời gian nhận: ${dinhDangGio.format(Date())}")
            appendLine()
            val danhSachChiSo = chiSoTheoLoai(loai, payload)
            if (danhSachChiSo.isEmpty()) {
                appendLine("Cloud đã gửi dữ liệu nhưng chưa nhận ra định dạng chỉ số.")
                appendLine("Dữ liệu thô:")
                payload.keys().forEach { khoa -> appendLine("$khoa: ${payload.opt(khoa)}") }
            } else {
                danhSachChiSo.forEach { appendLine(it) }
            }
            if (deviceId.isBlank()) appendLine("Lưu ý: bản tin cloud không có Device ID rõ ràng.")
        }
    }

    private fun xacDinhLoaiThietBi(goc: JSONObject, payload: JSONObject): String {
        val topic = goc.optString("topic", "")
        return when {
            topic.contains("grid_tie_inverter", ignoreCase = true) || payload.has("dc_voltage") -> "Inverter hòa lưới"
            topic.contains("mppt_charger", ignoreCase = true) || payload.has("pv_voltage") -> "Sạc MPPT"
            else -> "Chưa xác định"
        }
    }

    private fun chiSoTheoLoai(loai: String, payload: JSONObject): List<String> {
        val inverter = listOf(
            dongChiSo(payload, "dc_voltage", "Điện áp DC", "V"),
            dongChiSo(payload, "ac_voltage", "Điện áp AC/lưới", "V"),
            dongChiSo(payload, "output_power", "Công suất hòa lưới", "W"),
            dongChiSo(payload, "limmiter_power", "Công suất lấy lưới", "W"),
            dongChiSo(payload, "limmiter_today", "Điện lưới hôm nay", "kWh"),
            dongChiSo(payload, "limmiter_total", "Tổng điện lưới", "kWh"),
            dongChiSo(payload, "energy_today", "Sản lượng hôm nay", "kWh"),
            dongChiSo(payload, "energy_total", "Tổng sản lượng", "kWh"),
            dongChiSo(payload, "temperature", "Nhiệt độ", "°C"),
        ).filterNotNull()
        val sacMppt = listOf(
            dongChiSo(payload, "pv_voltage", "Điện áp pin PV", "V"),
            dongChiSo(payload, "pv_current", "Dòng pin PV", "A"),
            dongChiSo(payload, "bat_voltage", "Điện áp ắc quy", "V"),
            dongChiSo(payload, "bat_current", "Dòng sạc ắc quy", "A"),
            dongChiSo(payload, "charge_power", "Công suất sạc", "W"),
            dongChiSo(payload, "today_kwh", "Sạc hôm nay", "kWh"),
            dongChiSo(payload, "total_kwh", "Tổng điện đã sạc", "kWh"),
            dongChiSo(payload, "temperature", "Nhiệt độ", "°C"),
            dongTrangThaiSac(payload),
        ).filterNotNull()
        return when (loai) {
            "Inverter hòa lưới" -> inverter
            "Sạc MPPT" -> sacMppt
            else -> inverter.ifEmpty { sacMppt }
        }
    }

    private fun dongChiSo(payload: JSONObject, khoa: String, ten: String, donVi: String): String? {
        if (!payload.has(khoa) || payload.isNull(khoa)) return null
        return "$ten: ${payload.opt(khoa)} $donVi"
    }

    private fun dongTrangThaiSac(payload: JSONObject): String? {
        if (!payload.has("status") || payload.isNull("status")) return null
        val trangThai = if (payload.optInt("status") == 1) "Đang sạc" else "Nghỉ"
        return "Trạng thái sạc: $trangThai"
    }

    private fun taoTheThongTin(tieuDe: String, noiDung: String): TextView {
        return TextView(this).apply {
            text = "$tieuDe\n$noiDung"
            textSize = 15f
            setTextColor(Color.rgb(20, 83, 45))
            setPadding(20, 18, 20, 18)
            setBackgroundColor(Color.WHITE)
            val khoangCach = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
            khoangCach.setMargins(0, 0, 0, 18)
            layoutParams = khoangCach
        }
    }
}
