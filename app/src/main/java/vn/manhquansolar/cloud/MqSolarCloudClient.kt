package vn.manhquansolar.cloud

import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.math.min

data class TrangThaiKetNoi(
    val dangKetNoi: Boolean,
    val thongDiep: String,
    val lanKetNoiLai: Int,
    val lanCapNhatCuoi: Long,
)

class MqSolarCloudClient(
    private val guiTrangThai: (TrangThaiKetNoi) -> Unit,
    private val guiThietBiDangKy: (List<String>) -> Unit,
    private val guiDuLieu: (String, JSONObject) -> Unit,
) {
    private val mayKhach = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val xuLyChinh = Handler(Looper.getMainLooper())

    private var webSocket: WebSocket? = null
    private var token: String = ""
    private var danhSachThietBi: List<String> = emptyList()
    private var dangDungChuDong = true
    private var lanKetNoiLai = 0
    private var lanCapNhatCuoi = 0L
    private var theKetNoi = 0L

    fun ketNoi(tokenMoi: String, thietBiCsv: String) {
        token = tokenMoi.trim()
        danhSachThietBi = thietBiCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        dangDungChuDong = false
        lanKetNoiLai = 0
        theKetNoi += 1
        dongKetNoiHienTai()
        moKetNoiMoi()
    }

    fun dung() {
        dangDungChuDong = true
        theKetNoi += 1
        xuLyChinh.removeCallbacksAndMessages(null)
        webSocket?.close(1000, "Người dùng ngắt kết nối")
        webSocket = null
        phatTrangThai(false, "Đã ngắt kết nối", lanKetNoiLai)
    }

    private fun moKetNoiMoi() {
        if (dangDungChuDong) return
        if (token.isBlank() || danhSachThietBi.isEmpty()) {
            phatTrangThai(false, "Vui lòng nhập token và ít nhất một mã thiết bị", lanKetNoiLai)
            return
        }

        phatTrangThai(false, "Đang kết nối tới Cloud Mạnh Quân Solar...", lanKetNoiLai)
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.manhquansolar.io.vn")
            .addPathSegment("ws")
            .addQueryParameter("token", token)
            .build()
        val request = Request.Builder().url(url).build()
        webSocket = mayKhach.newWebSocket(request, langNgheWebSocket)
    }

    private val langNgheWebSocket = object : WebSocketListener() {
        override fun onOpen(ws: WebSocket, response: Response) {
            lanKetNoiLai = 0
            phatTrangThai(true, "Đã kết nối cloud, đang đăng ký thiết bị", lanKetNoiLai)
            val payload = JSONObject()
                .put("devices", JSONArray(danhSachThietBi))
            val goiDangKy = JSONObject()
                .put("topic", "subscribe")
                .put("payload", payload)
            ws.send(goiDangKy.toString())
        }

        override fun onMessage(ws: WebSocket, text: String) {
            xuLyBanTin(text)
        }

        override fun onMessage(ws: WebSocket, bytes: ByteString) {
            xuLyBanTin(bytes.utf8())
        }

        private fun xuLyBanTin(text: String) {
            val jsonGoc = runCatching { JSONObject(text) }.getOrNull() ?: return
            val json = moPhongBi(jsonGoc)
            val payload = docPayload(json)
            val deviceId = docDeviceId(jsonGoc, json)
            if (deviceId.isNotBlank() && laDuLieuDo(payload)) {
                lanCapNhatCuoi = System.currentTimeMillis()
                val banTinChuan = JSONObject(json.toString())
                    .put("deviceId", deviceId)
                    .put("payload", payload)
                xuLyChinh.post { guiDuLieu(deviceId, banTinChuan) }
                phatTrangThai(true, "Đang nhận dữ liệu từ $deviceId", lanKetNoiLai)
            } else if (jsonGoc.optBoolean("ok") || json.optBoolean("ok")) {
                val daDangKy = docDanhSachDaDangKy(jsonGoc).ifEmpty { docDanhSachDaDangKy(json) }
                if (daDangKy.isNotEmpty()) xuLyChinh.post { guiThietBiDangKy(daDangKy) }
                phatTrangThai(true, "Đã đăng ký thiết bị thành công", lanKetNoiLai)
            }
        }

        override fun onClosed(ws: WebSocket, code: Int, reason: String) {
            webSocket = null
            if (!dangDungChuDong) lenLichKetNoiLai("Cloud đã đóng kết nối: $reason")
        }

        override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
            webSocket = null
            if (!dangDungChuDong) lenLichKetNoiLai("Mất kết nối cloud: ${t.message ?: "không rõ lỗi"}")
        }
    }

    private fun moPhongBi(json: JSONObject): JSONObject {
        for (khoa in listOf("data", "message", "body")) {
            json.optJSONObject(khoa)?.let { return it }
            val chuoi = json.optString(khoa)
            if (chuoi.startsWith("{")) runCatching { JSONObject(chuoi) }.getOrNull()?.let { return it }
        }
        return json
    }

    private fun docPayload(json: JSONObject): JSONObject {
        json.optJSONObject("payload")?.let { return it }
        val payloadChuoi = json.optString("payload")
        if (payloadChuoi.startsWith("{")) {
            runCatching { JSONObject(payloadChuoi) }.getOrNull()?.let { return it }
        }
        return json
    }

    private fun docDeviceId(goc: JSONObject, banTin: JSONObject): String {
        for (json in listOf(goc, banTin, docPayload(banTin))) {
            for (khoa in listOf("deviceId", "device_id", "device", "id")) {
                val giaTri = json.optString(khoa).trim()
                if (giaTri.isNotEmpty()) return giaTri
            }
        }
        return if (danhSachThietBi.size == 1) danhSachThietBi.first() else ""
    }

    private fun laDuLieuDo(payload: JSONObject): Boolean {
        val khoaDo = setOf(
            "dc_voltage", "ac_voltage", "output_power", "limmiter_power",
            "energy_today", "pv_voltage", "pv_current", "bat_voltage",
            "bat_current", "charge_power", "today_kwh", "temperature",
        )
        return payload.keys().asSequence().any { it in khoaDo }
    }

    private fun docDanhSachDaDangKy(json: JSONObject): List<String> {
        val mang = json.optJSONArray("subscribed") ?: return emptyList()
        return List(mang.length()) { index -> mang.optString(index) }.filter { it.isNotBlank() }
    }

    private fun lenLichKetNoiLai(lyDo: String) {
        lanKetNoiLai += 1
        val treGiay = min(60, when {
            lanKetNoiLai <= 1 -> 2
            lanKetNoiLai == 2 -> 5
            lanKetNoiLai == 3 -> 10
            lanKetNoiLai == 4 -> 20
            else -> 60
        })
        phatTrangThai(false, "$lyDo. Sẽ thử lại sau $treGiay giây", lanKetNoiLai)
        val theLucLenLich = theKetNoi
        xuLyChinh.postDelayed({
            if (!dangDungChuDong && theLucLenLich == theKetNoi) moKetNoiMoi()
        }, treGiay * 1000L)
    }

    private fun dongKetNoiHienTai() {
        webSocket?.cancel()
        webSocket = null
    }

    private fun phatTrangThai(dangKetNoi: Boolean, thongDiep: String, soLan: Int) {
        xuLyChinh.post {
            guiTrangThai(TrangThaiKetNoi(dangKetNoi, thongDiep, soLan, lanCapNhatCuoi))
        }
    }
}
