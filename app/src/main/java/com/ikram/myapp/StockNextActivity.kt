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
import java.util.Locale
import kotlin.math.abs

/**
 * Halaman BANK STOCKNEXT: kas akun resmi aplikasi, piutang
 * yang sedang beredar, daftar bot yang sedang meminjam
 * (sisa utang, pokok, bunga, cicilan, status bayarnya),
 * dan catatan pinjaman terbaru (cair / lunas / gagal /
 * likuidasi). StockNext meminjamkan kas biaya adminnya ke
 * bot yang yakin membeli tapi kekurangan tunai — berbunga
 * flat seperti pinjaman pemain, dicicil tiap 40 langkah
 * pasar, dan gagal bayar 2x berturut-turut berujung
 * likuidasi paksa. Pasar tetap hidup di halaman ini juga
 * (mesin harga, bot, dan jam pinjaman berjalan). Semua
 * daftar dirender sebagai teks berformat di TextView —
 * ringan, tanpa library tambahan.
 */
class StockNextActivity : AppCompatActivity() {

    private lateinit var tvKas: TextView
    private lateinit var tvPeminjam: TextView
    private lateinit var tvCatatan: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val emas = Color.parseColor("#E8C33D")
    private val merah = Color.parseColor("#EA3943")
    private val hijau = Color.parseColor("#16C784")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")
    private val putih = Color.parseColor("#FFFFFF")

    /** Mesin pasar selama halaman bank tampil. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            if (berubah) {
                DataSaham.simpan(this@StockNextActivity)
                tampilkan()
            }
            val kejadian = DataSaham.prosesDetik(this@StockNextActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@StockNextActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
                tampilkan()
            }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_stocknext)

        tvKas = findViewById(R.id.tvKasStockNext)
        tvPeminjam = findViewById(R.id.tvDaftarPeminjam)
        tvCatatan = findViewById(R.id.tvCatatanPinjaman)
        findViewById<TextView>(R.id.btnKembaliStockNext).setOnClickListener {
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
        val peminjam = DataSaham.daftarPeminjam()
        tvKas.text =
            "Kas StockNext: ${teksRp(DataSaham.saldoStockNext)}\n" +
                "Piutang beredar: ${teksRp(DataSaham.totalPiutang())} " +
                "(${peminjam.size} peminjam)\n" +
                "Total bunga diterima: " +
                teksRp(DataSaham.totalBungaStockNext) +
                "\nPosisi saham SNXT: " +
                "${DataSaham.lotStockNext} lot" +
                if (DataSaham.lotStockNext > 0) {
                    " (rata-rata beli " +
                        teksRp(DataSaham.rataStockNext.toLong()) + ")"
                } else 
        tvPeminjam.text = susunPeminjam(peminjam)
        tvCatatan.text = susunCatatan(DataSaham.daftarCatatanPinjaman())
    }

    /** Daftar peminjam sebagai satu teks berformat: nama
     *  (tebal), rincian utangnya, lalu status bayarnya. */
    private fun susunPeminjam(
        daftar: List<BotState>
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        if (daftar.isEmpty()) {
            sb.append(
                "Belum ada bot yang meminjam.\n\n" +
                    "Begitu kas StockNext terisi dari biaya " +
                    "admin penjualan dan ada bot yang yakin " +
                    "membeli tapi tunainya kurang, pinjaman " +
                    "pertama akan cair dan peminjamnya muncul " +
                    "di sini."
            )
            return sb
        }
        for ((i, b) in daftar.withIndex()) {
            if (i > 0) sb.append("\n\n")

            val awal1 = sb.length
            sb.append("🤖 ${b.nama}")
            sb.setSpan(
                StyleSpan(Typeface.BOLD), awal1, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(putih), awal1, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            sb.append("\n")
            val awal2 = sb.length
            sb.append(
                "Sisa utang ${teksRp(b.utang)} • pokok " +
                    "${teksRp(b.utangPokok)} • bunga " +
                    "${(b.bungaBot * 100).toInt()}%/angsuran • " +
                    DataSaham.labelGaya(b.gaya)
            )
            sb.setSpan(
                ForegroundColorSpan(netral), awal2, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            sb.append("\n")
            val awal3 = sb.length
            val status = if (b.gagalBot > 0)
                "⚠ Menunggak ${b.gagalBot}x — sekali lagi gagal = likuidasi"
            else "Lancar"
            sb.append(
                "Cicilan ${teksRp(b.angsuranBot)} • sisa " +
                    "${b.sisaTenorBot} kali • $status"
            )
            sb.setSpan(
                RelativeSizeSpan(0.85f), awal3, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(
                    if (b.gagalBot > 0) merah else hijau
                ),
                sb.length - status.length, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(abu), awal3,
                sb.length - status.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    /** Catatan pinjaman terbaru sebagai teks berformat. */
    private fun susunCatatan(
        daftar: List<DataSaham.BarisPinjaman>
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        if (daftar.isEmpty()) {
            sb.append("Belum ada catatan pinjaman.")
            return sb
        }
        for ((i, c) in daftar.withIndex()) {
            if (i > 0) sb.append("\n")
            val ikon = when (c.jenis) {
                "PINJAM" -> "🏦"
                "LUNAS" -> "✅"
                "GAGAL" -> "⚠️"
                "LIKUIDASI" -> "⚖️"
                "BANGKIT" -> "♻️"
                "HIBAH" -> "🎁"
                "RESTRUK" -> "🔧"
                else -> "•"
            }
            val awal = sb.length
            val baris = "$ikon ${c.nama} ${c.jenis.lowercase(lokal)} " +
                "${teksRp(c.jumlah)} • ${c.jam}"
            sb.append(baris)
            sb.setSpan(
                ForegroundColorSpan(
                    when (c.jenis) {
                        "PINJAM" -> emas
                        "LUNAS" -> hijau
                        "GAGAL", "LIKUIDASI" -> merah
                        "BANGKIT" -> hijau
                        "HIBAH" -> hijau
                        "RESTRUK" -> emas
                        else -> netral
                    }
                ), awal, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    private fun teksRp(v: Long): String =
        "Rp " + formatAngka.format(abs(v))
}
