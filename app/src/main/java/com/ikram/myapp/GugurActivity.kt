package com.ikram.myapp

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Halaman RIWAYAT BOT GUGUR: daftar semua bot yang pernah
 * bangkrut di pasar ini, terbaru di depan — nama, gaya,
 * modal awal, sisa kekayaan saat gugur, total kerugiannya
 * (rupiah dan persen), dan waktu gugurnya. Di kepala halaman
 * ada ringkasan: jumlah bot gugur dan total seluruh kerugian
 * mereka sepanjang masa.
 *
 * Pasar tetap hidup di halaman ini juga (mesin harga, bot,
 * dan jam pinjaman berjalan), jadi bot yang gugur selagi
 * halaman ini terbuka langsung masuk daftar. Daftar dirender
 * sebagai SATU teks berformat di satu TextView — ringan
 * walau catatannya banyak, tanpa library tambahan.
 */
class GugurActivity : AppCompatActivity() {

    private lateinit var tvDaftar: TextView
    private lateinit var tvRingkasan: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val formatTanggal = SimpleDateFormat("d MMM yyyy HH:mm", lokal)
    private val merah = Color.parseColor("#EA3943")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")
    private val putih = Color.parseColor("#FFFFFF")

    /** Mesin pasar selama halaman riwayat tampil. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            if (berubah) {
                DataSaham.simpan(this@GugurActivity)
                tampilkan()
            }
            val kejadian = DataSaham.prosesDetik(this@GugurActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@GugurActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
                tampilkan()
            }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_gugur)

        tvDaftar = findViewById(R.id.tvDaftarGugur)
        tvRingkasan = findViewById(R.id.tvRingkasanGugur)
        findViewById<TextView>(R.id.btnKembaliGugur).setOnClickListener {
            finish()
        }

        DataSaham.muat(this)
        tampilkan()
    }

    override fun onResume() {
        super.onResume()
        DataSaham.muat(this)
        tampilkan()
        handler.removeCallbacks(mesinHarga)
        handler.post(mesinHarga)
    }

    override fun onPause() {
        handler.removeCallbacks(mesinHarga)
        DataSaham.simpan(this)
        super.onPause()
    }

    private fun tampilkan() {
        tvRingkasan.text =
            "Total ${DataSaham.totalGugur} bot gugur • " +
            "Total kerugian ${teksRp(DataSaham.totalRugiGugur)}"
        tvDaftar.text = susunDaftar(DataSaham.daftarGugur())
    }

    /** Menyusun daftar gugur sebagai satu teks berformat:
     *  tiap catatan tiga baris — nama (tebal), perjalanan
     *  modalnya, lalu kerugian berwarna merah + gaya + waktu. */
    private fun susunDaftar(
        daftar: List<DataSaham.CatatanGugur>
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        if (daftar.isEmpty()) {
            sb.append(
                "Belum ada bot yang gugur.\n\n" +
                    "Pasar masih utuh — untuk sekarang. Bot yang " +
                    "kekayaannya jatuh di bawah batas hidupnya " +
                    "akan tercatat di sini selamanya."
            )
            return sb
        }
        for ((i, g) in daftar.withIndex()) {
            if (i > 0) sb.append("\n\n")

            // Baris 1: nama bot yang gugur, tebal.
            val awal1 = sb.length
            sb.append("💀 ${g.nama}")
            sb.setSpan(
                StyleSpan(Typeface.BOLD), awal1, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(putih), awal1, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            // Baris 2: modal awal -> sisa saat gugur.
            sb.append("\n")
            val awal2 = sb.length
            sb.append(
                "Modal ${teksRp(g.modalAwal)} → sisa ${teksRp(g.sisa)}"
            )
            sb.setSpan(
                ForegroundColorSpan(netral), awal2, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            // Baris 3: total kerugian (merah) + gaya + waktu.
            sb.append("\n")
            val awal3 = sb.length
            val persen = if (g.modalAwal > 0)
                g.rugi * 100.0 / g.modalAwal else 0.0
            val teksRugi = "Rugi ${teksRp(g.rugi)} " +
                "(${String.format(lokal, "%.1f", persen)}%)"
            sb.append(
                "$teksRugi • ${DataSaham.labelGaya(g.gaya)} • " +
                    formatTanggal.format(Date(g.waktu))
            )
            sb.setSpan(
                RelativeSizeSpan(0.85f), awal3, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(merah), awal3,
                awal3 + teksRugi.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(abu),
                awal3 + teksRugi.length, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    private fun teksRp(v: Long): String =
        "Rp " + formatAngka.format(abs(v))
}
