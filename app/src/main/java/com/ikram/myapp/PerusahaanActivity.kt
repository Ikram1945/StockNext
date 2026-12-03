package com.ikram.myapp

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Halaman PERUSAHAAN (fitur baru): empat perusahaan di
 * balik empat saham pasar — produksi, impor, penjualan
 * domestik, ekspor, kas, dan laba mereka, plus catatan
 * kejadian usaha terbaru. Simulasinya sistem tertutup
 * sendiri (lihat Perusahaan.kt): kas perusahaan bukan
 * uang pasar dan tidak mengalir ke kolam/saldo/kas
 * StockNext. Pasar tetap hidup di halaman ini juga
 * (mesin harga, bot, dan jam pinjaman berjalan), dan
 * perusahaan ikut berputar bersama langkah pasar.
 */
class PerusahaanActivity : AppCompatActivity() {

    private lateinit var tvRingkasan: TextView
    private lateinit var tvDaftar: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val merah = Color.parseColor("#EA3943")
    private val hijau = Color.parseColor("#16C784")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")
    private val putih = Color.parseColor("#FFFFFF")
    private val biru = Color.parseColor("#4FA3FF")

    /** Mesin pasar selama halaman perusahaan tampil. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            if (berubah) {
                DataSaham.simpan(this@PerusahaanActivity)
                tampilkan()
            }
            val kejadian = DataSaham.prosesDetik(this@PerusahaanActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(
                    this@PerusahaanActivity, kejadian, Toast.LENGTH_LONG
                ).show()
                tampilkan()
            }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_perusahaan)

        tvRingkasan = findViewById(R.id.tvRingkasanPerusahaan)
        tvDaftar = findViewById(R.id.tvPerusahaan)
        findViewById<TextView>(R.id.btnKembaliPerusahaan).setOnClickListener {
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
            "Total kas perusahaan: ${teksRp(PerusahaanSim.totalKas())}\n" +
                "Total laba terkumpul: ${teksRp(PerusahaanSim.totalLaba())}"
        tvDaftar.text = susunDaftar()
    }

    /** Empat kartu perusahaan + catatan kejadian, sebagai
     *  satu teks berformat. */
    private fun susunDaftar(): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        for ((i, p) in PerusahaanSim.daftar.withIndex()) {
            if (i > 0) sb.append("\n\n")
            val awalNama = sb.length
            sb.append("${p.nama} (${p.kodeSaham})")
            sb.setSpan(
                StyleSpan(Typeface.BOLD),
                awalNama, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(putih),
                awalNama, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.append("\n${p.sektor} • Siklus ke-${angka(p.siklus)}")
            sb.append(
                "\nKas: ${teksRp(p.kas)} • Stok: " +
                    "${angka(p.stok)} ${p.satuan}"
            )
            sb.append(
                "\nSiklus terakhir — Produksi: ${angka(p.produksiTerakhir)}" +
                    " • Impor: ${angka(p.imporTerakhir)}" +
                    " • Jual: ${angka(p.jualTerakhir)}" +
                    " • Ekspor: ${angka(p.eksporTerakhir)}"
            )
            sb.append(
                "\nPermintaan — Domestik: ${angka(p.permintaanDomestik)}" +
                    " • Ekspor: ${angka(p.permintaanEkspor)}"
            )
            val awalLaba = sb.length
            sb.append(
                "\nLaba siklus: ${teksTanda(p.labaTerakhir)}" +
                    " • Total: ${teksTanda(p.labaTotal)}"
            )
            sb.setSpan(
                ForegroundColorSpan(
                    if (p.labaTerakhir >= 0) hijau else merah
                ),
                awalLaba, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }

        val catatan = PerusahaanSim.catatan()
        sb.append("\n\n")
        val awalJudul = sb.length
        sb.append("Catatan Kejadian")
        sb.setSpan(
            StyleSpan(Typeface.BOLD),
            awalJudul, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        sb.setSpan(
            ForegroundColorSpan(biru),
            awalJudul, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        if (catatan.isEmpty()) {
            sb.append(
                "\nBelum ada kejadian. Perusahaan berputar " +
                    "satu siklus tiap 100 langkah pasar — " +
                    "biarkan pasar berjalan sebentar."
            )
        } else {
            for (c in catatan) sb.append("\n• $c")
        }
        return sb
    }

    private fun angka(v: Long): String = formatAngka.format(v)

    private fun teksRp(v: Long): String =
        (if (v < 0) "-Rp " else "Rp ") + formatAngka.format(abs(v))

    private fun teksTanda(v: Long): String =
        (if (v > 0) "+" else "") + teksRp(v)
}
