package com.ikram.myapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.NumberFormat
import java.util.Locale

/**
 * Halaman Pinjaman Bank: skor kredit, status pinjaman yang sedang
 * berjalan, pilihan jumlah pinjaman, dan aturan mainnya.
 *
 * Jam angsuran ikut berjalan di halaman ini juga (lewat
 * DataSaham.prosesDetik), sama seperti di menu aset dan halaman
 * saham.
 */
class PinjamanActivity : AppCompatActivity() {

    private lateinit var tvSkorKredit: TextView
    private lateinit var tvLabelSkor: TextView
    private lateinit var tvLimitKredit: TextView
    private lateinit var tvStatusPinjamanDetail: TextView
    private lateinit var btnBayarAngsuranPinjaman: MaterialButton

    private val nominalPilihan = longArrayOf(
        10_000_000L, 25_000_000L, 50_000_000L, 100_000_000L, 200_000_000L
    )
    private val barisIds = intArrayOf(
        R.id.barisPinjam1, R.id.barisPinjam2, R.id.barisPinjam3,
        R.id.barisPinjam4, R.id.barisPinjam5
    )
    private val nominalIds = intArrayOf(
        R.id.tvNominalPinjam1, R.id.tvNominalPinjam2, R.id.tvNominalPinjam3,
        R.id.tvNominalPinjam4, R.id.tvNominalPinjam5
    )
    private val detailIds = intArrayOf(
        R.id.tvDetailPinjam1, R.id.tvDetailPinjam2, R.id.tvDetailPinjam3,
        R.id.tvDetailPinjam4, R.id.tvDetailPinjam5
    )

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")
    private val kuning = Color.parseColor("#E8C33D")
    private val oranye = Color.parseColor("#E8863D")
    private val abu = Color.parseColor("#8A94A6")

    /** Mesin pasar + jam angsuran selama halaman bank tampil:
     *  harga kedua saham dan bot tetap berjalan di sini juga. */
    private val jamPinjaman = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            if (berubah) DataSaham.simpan(this@PinjamanActivity)
            val kejadian = DataSaham.prosesDetik(this@PinjamanActivity, 1.5)
            if (kejadian != null) {
                Toast.makeText(this@PinjamanActivity, kejadian, Toast.LENGTH_LONG)
                    .show()
            }
            if (DataSaham.pinjamanAktif || kejadian != null) tampilkan()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pinjaman)

        tvSkorKredit = findViewById(R.id.tvSkorKredit)
        tvLabelSkor = findViewById(R.id.tvLabelSkor)
        tvLimitKredit = findViewById(R.id.tvLimitKredit)
        tvStatusPinjamanDetail = findViewById(R.id.tvStatusPinjamanDetail)
        btnBayarAngsuranPinjaman = findViewById(R.id.btnBayarAngsuranPinjaman)

        findViewById<TextView>(R.id.btnKembaliPinjaman).setOnClickListener {
            finish()
        }
        btnBayarAngsuranPinjaman.setOnClickListener {
            val hasil = DataSaham.bayarAngsuranManual(this)
            Toast.makeText(this, hasil, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        for (i in nominalPilihan.indices) {
            findViewById<View>(barisIds[i]).setOnClickListener {
                konfirmasiPinjam(nominalPilihan[i])
            }
        }

        DataSaham.muat(this)
        tampilkan()
    }

    override fun onResume() {
        super.onResume()
        DataSaham.muat(this)
        tampilkan()
        handler.removeCallbacks(jamPinjaman)
        handler.post(jamPinjaman)
    }

    override fun onPause() {
        handler.removeCallbacks(jamPinjaman)
        DataSaham.simpan(this)
        super.onPause()
    }

    private fun tampilkan() {
        // Skor kredit
        tvSkorKredit.text = DataSaham.skorKredit.toString()
        tvLabelSkor.text = DataSaham.labelSkor()
        tvLabelSkor.setTextColor(
            when {
                DataSaham.skorKredit >= 650 -> hijau
                DataSaham.skorKredit >= 500 -> kuning
                DataSaham.skorKredit >= 350 -> oranye
                else -> merah
            }
        )
        val bungaPersen = (DataSaham.bungaPerAngsuran() * 100)
            .toInt().toString()
        tvLimitKredit.text = "Limit pinjaman: ${teksRp(DataSaham.limitKredit())}" +
            " • Bunga $bungaPersen% per angsuran"

        // Status pinjaman
        if (DataSaham.pinjamanAktif) {
            val tempo = maxOf(0, 60 - DataSaham.detikKeAngsuran.toInt())
            val bungaAktif = (DataSaham.bungaPinjaman * 100).toInt().toString()
            tvStatusPinjamanDetail.text =
                "Pinjaman berjalan (bunga $bungaAktif% per angsuran)\n" +
                    "Sisa utang: ${teksRp(DataSaham.sisaUtang)}\n" +
                    "Angsuran: ${teksRp(DataSaham.angsuranPerPeriode)} " +
                    "• sisa ${DataSaham.sisaTenor}x • tempo ${tempo} dtk\n" +
                    "Tunggakan: ${DataSaham.tunggakan}/2 " +
                    "(2x gagal berturut-turut = sita aset)"
            tvStatusPinjamanDetail.setTextColor(
                if (DataSaham.tunggakan > 0) merah
                else Color.parseColor("#C7CEDA")
            )
        } else {
            tvStatusPinjamanDetail.text =
                "Tidak ada pinjaman aktif. Pilih jumlah di bawah untuk mengajukan."
            tvStatusPinjamanDetail.setTextColor(Color.parseColor("#C7CEDA"))
        }
        btnBayarAngsuranPinjaman.isEnabled = DataSaham.pinjamanAktif

        // Pilihan pinjaman
        val bunga = DataSaham.bungaPerAngsuran()
        for (i in nominalPilihan.indices) {
            val nominal = nominalPilihan[i]
            val tvNominal = findViewById<TextView>(nominalIds[i])
            val tvDetail = findViewById<TextView>(detailIds[i])
            val baris = findViewById<View>(barisIds[i])
            val total = (nominal * (1.0 + bunga * 6)).toLong()
            val angsuran = (total + 5) / 6
            tvNominal.text = teksRp(nominal)
            when {
                DataSaham.pinjamanAktif -> {
                    tvDetail.text = "Lunasi pinjaman berjalan dulu"
                    baris.isEnabled = false
                    baris.alpha = 0.45f
                }
                nominal > DataSaham.limitKredit() -> {
                    tvDetail.text = "Melebihi limit kreditmu " +
                        "(${teksRp(DataSaham.limitKredit())})"
                    baris.isEnabled = false
                    baris.alpha = 0.45f
                }
                else -> {
                    tvDetail.text = "Total bayar ${teksRp(total)} • " +
                        "Angsuran ${teksRp(angsuran)} x 6"
                    baris.isEnabled = true
                    baris.alpha = 1.0f
                }
            }
        }
    }

    private fun konfirmasiPinjam(nominal: Long) {
        if (DataSaham.pinjamanAktif) {
            Toast.makeText(
                this,
                "Masih ada pinjaman berjalan. Lunasi dulu.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        if (nominal > DataSaham.limitKredit()) {
            Toast.makeText(
                this,
                "Jumlah ini melebihi limit kreditmu.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val bunga = DataSaham.bungaPerAngsuran()
        val total = (nominal * (1.0 + bunga * 6)).toLong()
        val angsuran = (total + 5) / 6
        AlertDialog.Builder(this)
            .setTitle("Ajukan Pinjaman ${teksRp(nominal)}?")
            .setMessage(
                "Dana cair ke saldo sekarang.\n" +
                    "Total yang harus dibayar: ${teksRp(total)}\n" +
                    "Angsuran ${teksRp(angsuran)} tiap 60 detik, 6 kali.\n" +
                    "Gagal bayar 2x berturut-turut: bank menyita asetmu."
            )
            .setNegativeButton("Batal", null)
            .setPositiveButton("Ajukan") { _, _ ->
                if (DataSaham.ajukanPinjaman(this, nominal)) {
                    Toast.makeText(
                        this,
                        "Pinjaman ${teksRp(nominal)} cair ke saldo.",
                        Toast.LENGTH_LONG
                    ).show()
                    tampilkan()
                }
            }
            .show()
    }

    private fun teksRp(v: Long): String = "Rp " + formatAngka.format(v)
}
