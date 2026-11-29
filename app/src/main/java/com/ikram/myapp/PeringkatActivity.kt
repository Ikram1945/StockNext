package com.ikram.myapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/**
 * Halaman PERINGKAT KEKAYAAN: papan peringkat semua peserta
 * pasar — pengguna + dua puluh bot pedagang — diurutkan dari
 * kekayaan bersih terbesar (tunai + nilai saham; pengguna
 * dikurangi utang banknya).
 *
 * Pasar tetap hidup di halaman ini juga: mesin harga, bot, dan
 * jam pinjaman berjalan seperti di halaman lain, dan papan
 * digambar ulang tiap langkah supaya peringkat bergerak langsung.
 */
class PeringkatActivity : AppCompatActivity() {

    private lateinit var wadah: LinearLayout
    private lateinit var tvPosisiSaya: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")
    private val abu = Color.parseColor("#8A94A6")
    private val netral = Color.parseColor("#C7CEDA")
    private val emas = Color.parseColor("#E8C33D")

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

        wadah = findViewById(R.id.wadahPeringkat)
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

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()

    private fun tampilkan() {
        val daftar = DataSaham.peringkat()
        val posisiku = daftar.indexOfFirst { it.pemain }
        if (posisiku >= 0) {
            val saya = daftar[posisiku]
            tvPosisiSaya.text = "Posisimu: #${posisiku + 1} dari " +
                "${daftar.size} peserta • Kekayaan bersih " +
                teksRp(saya.kekayaan)
        }

        wadah.removeAllViews()
        for ((i, p) in daftar.withIndex()) {
            wadah.addView(buatBaris(i, p))
        }
    }

    /** Satu baris peringkat, dibangun dari kode: medali untuk
     *  tiga teratas, nama + keterangan, rincian tunai/saham/P-L,
     *  dan kekayaan bersih di kanan. Baris pengguna disorot. */
    private fun buatBaris(i: Int, p: DataSaham.PesertaPeringkat): LinearLayout {
        val baris = LinearLayout(this)
        baris.orientation = LinearLayout.HORIZONTAL
        baris.gravity = Gravity.CENTER_VERTICAL
        baris.setPadding(dp(12), dp(10), dp(12), dp(10))
        baris.setBackgroundColor(
            Color.parseColor(if (p.pemain) "#0E2E22" else "#12234A")
        )
        val lpBaris = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        if (i > 0) lpBaris.topMargin = dp(8)
        baris.layoutParams = lpBaris

        val tvPeringkat = TextView(this)
        tvPeringkat.text = when (i) {
            0 -> "🥇"
            1 -> "🥈"
            2 -> "🥉"
            else -> "#${i + 1}"
        }
        tvPeringkat.setTextColor(if (i < 3) emas else abu)
        tvPeringkat.textSize = if (i < 3) 20f else 15f
        tvPeringkat.setTypeface(tvPeringkat.typeface, android.graphics.Typeface.BOLD)
        tvPeringkat.layoutParams = LinearLayout.LayoutParams(
            dp(44), ViewGroup.LayoutParams.WRAP_CONTENT
        )
        baris.addView(tvPeringkat)

        val tengah = LinearLayout(this)
        tengah.orientation = LinearLayout.VERTICAL
        tengah.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        )

        val tvNama = TextView(this)
        tvNama.text = if (p.pemain) "⭐ ${p.nama}" else p.nama
        tvNama.setTextColor(Color.parseColor("#FFFFFF"))
        tvNama.textSize = 15f
        tvNama.setTypeface(tvNama.typeface, android.graphics.Typeface.BOLD)
        tengah.addView(tvNama)

        val tvKet = TextView(this)
        tvKet.text = p.keterangan
        tvKet.setTextColor(abu)
        tvKet.textSize = 11f
        tengah.addView(tvKet)

        val tvRincian = TextView(this)
        tvRincian.text = "Tunai ${teksRp(p.tunai)} • Saham " +
            teksRp(p.nilaiSaham)
        tvRincian.setTextColor(netral)
        tvRincian.textSize = 11f
        tengah.addView(tvRincian)

        val tvPl = TextView(this)
        tvPl.text = "Untung/rugi berjalan: " + teksPl(p.plBerjalan)
        tvPl.setTextColor(
            when {
                p.plBerjalan > 0 -> hijau
                p.plBerjalan < 0 -> merah
                else -> abu
            }
        )
        tvPl.textSize = 11f
        tengah.addView(tvPl)

        baris.addView(tengah)

        val tvKaya = TextView(this)
        tvKaya.text = teksRp(p.kekayaan)
        tvKaya.setTextColor(Color.parseColor("#FFFFFF"))
        tvKaya.textSize = 14f
        tvKaya.setTypeface(tvKaya.typeface, android.graphics.Typeface.BOLD)
        tvKaya.gravity = Gravity.END
        baris.addView(tvKaya)

        return baris
    }

    private fun teksRp(v: Long): String = "Rp " + formatAngka.format(v)

    /** "+ Rp 12.500" / "- Rp 3.000" / "Rp 0" */
    private fun teksPl(v: Long): String = when {
        v > 0 -> "+ " + teksRp(v)
        v < 0 -> "- " + teksRp(abs(v))
        else -> "Rp 0"
    }
}
