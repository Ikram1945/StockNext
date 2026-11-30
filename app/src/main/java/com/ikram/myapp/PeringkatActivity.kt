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
 * Halaman PERINGKAT KEKAYAAN: papan peringkat semua peserta
 * pasar — pengguna + seratus bot pedagang — diurutkan dari
 * kekayaan bersih terbesar (tunai + nilai saham; pengguna
 * dikurangi utang banknya).
 *
 * Pasar tetap hidup di halaman ini juga: mesin harga, bot, dan
 * jam pinjaman berjalan seperti di halaman lain, dan papan
 * digambar ulang tiap langkah supaya peringkat bergerak langsung.
 *
 * ANTI-BERAT: seluruh papan dirender sebagai SATU teks
 * berformat (Spannable) di dalam SATU TextView. Cara lama —
 * membangun 101 baris berisi masing-masing 6 TextView dari
 * kode, lalu membangunnya ulang setiap 1,5 detik — membuat
 * halaman ini tersendat. Satu TextView digambar ulang dengan
 * mudah walau pesertanya seratus; warna dan penebalan diatur
 * lewat span, tanpa library tambahan.
 */
class PeringkatActivity : AppCompatActivity() {

    private lateinit var tvPapan: TextView
    private lateinit var tvPosisiSaya: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")
    private val emas = Color.parseColor("#E8C33D")
    private val putih = Color.parseColor("#FFFFFF")

    /** Mesin pasar selama papan peringkat tampil. */
    private val mesinHarga = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            if (berubah) {
                DataSaham.simpan(this@PeringkatActivity)
                tampilkan()
            }
            val kejadian = DataSaham.prosesDetik(this@PeringkatActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@PeringkatActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
                tampilkan()
            }
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_peringkat)

        tvPapan = findViewById(R.id.tvPapan)
        tvPosisiSaya = findViewById(R.id.tvPosisiSaya)
        findViewById<TextView>(R.id.btnKembaliPeringkat).setOnClickListener {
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
        val daftar = DataSaham.peringkat()
        val posisiku = daftar.indexOfFirst { it.pemain }
        if (posisiku >= 0) {
            val saya = daftar[posisiku]
            tvPosisiSaya.text = "Posisimu: #${posisiku + 1} dari " +
                "${daftar.size} peserta • Kekayaan bersih " +
                teksRp(saya.kekayaan)
        }
        // Papan menampilkan 200 teratas saja (perintah
        // pengguna). Pemain yang berada di luar 200 tetap
        // ditampilkan sebagai baris penutup sesudah
        // pemisah, dengan nomor peringkat aslinya —
        // tidak ada yang hilang dari papannya sendiri.
        val tampil = daftar.take(200)
            .mapIndexed { i, p -> (i + 1) to p }
            .toMutableList()
        if (posisiku >= 200) {
            tampil.add((posisiku + 1) to daftar[posisiku])
        }
        tvPapan.text = susunPapan(tampil)
    }

    /** Menyusun papan sebagai satu teks berformat: tiap
     *  peserta tiga baris — peringkat + nama (tebal), kekayaan
     *  + keterangan, lalu rincian tunai/saham dan untung/rugi
     *  berjalan berwarna (lebih kecil). Baris pengguna diberi
     *  bintang dan nama keemasan. */
    private fun susunPapan(
        daftar: List<Pair<Int, DataSaham.PesertaPeringkat>>
    ): SpannableStringBuilder {
        val sb = SpannableStringBuilder()
        for ((urutan, pasangan) in daftar.withIndex()) {
            val (peringkat, p) = pasangan
            if (urutan > 0) {
                // Peringkat yang melompat berarti baris
                // pemain di luar 200 teratas: beri pemisah.
                sb.append(
                    if (peringkat != urutan + 1) "\n\n⋯\n\n"
                    else "\n\n"
                )
            }

            // Baris 1: medali/peringkat + nama, tebal.
            val medali = when (peringkat) {
                1 -> "🥇"
                2 -> "🥈"
                3 -> "🥉"
                else -> "#$peringkat"
            }
            val awal1 = sb.length
            sb.append("$medali ${if (p.pemain) "⭐ " else ""}${p.nama}")
            sb.setSpan(
                StyleSpan(Typeface.BOLD), awal1, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(if (p.pemain) emas else putih),
                awal1, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            // Baris 2: kekayaan (tebal) + keterangan gaya.
            sb.append("\n")
            val awal2 = sb.length
            val teksKaya = teksRp(p.kekayaan)
            sb.append("$teksKaya  •  ${p.keterangan}")
            sb.setSpan(
                StyleSpan(Typeface.BOLD), awal2, awal2 + teksKaya.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(abu), awal2 + teksKaya.length,
                sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            // Baris 3: rincian tunai/saham, kecil keabuan.
            sb.append("\n")
            val awal3 = sb.length
            sb.append(
                "Tunai ${teksRp(p.tunai)} • Saham ${teksRp(p.nilaiSaham)}"
            )
            sb.setSpan(
                RelativeSizeSpan(0.82f), awal3, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(netral), awal3, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )

            // Baris 4: untung/rugi berjalan, kecil berwarna.
            sb.append("\n")
            val awal4 = sb.length
            sb.append("Untung/rugi berjalan: ${teksPl(p.plBerjalan)}")
            sb.setSpan(
                RelativeSizeSpan(0.82f), awal4, sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            sb.setSpan(
                ForegroundColorSpan(
                    when {
                        p.plBerjalan > 0 -> hijau
                        p.plBerjalan < 0 -> merah
                        else -> abu
                    }
                ),
                awal4, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    private fun teksRp(v: Long): String = "Rp " + formatAngka.format(v)

    /** "+ Rp 12.500" / "- Rp 3.000" / "Rp 0" */
    private fun teksPl(v: Long): String = when {
        v > 0 -> "+ " + teksRp(v)
        v < 0 -> "- " + teksRp(abs(v))
        else -> "Rp 0"
    }
}
