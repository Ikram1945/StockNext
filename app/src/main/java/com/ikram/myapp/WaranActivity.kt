package com.ikram.myapp

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.text.NumberFormat
import java.util.Locale

/**
 * Halaman WARAN: saham kejutan berumur pendek. Menampilkan
 * babak berjalan (pra-pesan IPO 1 menit, lalu dagang
 * 10 menit), grafik harganya, kepemilikan pemain, dan
 * panel pesan / beli / jual. Mesin pasar tetap berjalan
 * selama halaman ini tampil, sama seperti halaman lain.
 */
class WaranActivity : AppCompatActivity() {

    private lateinit var tvNama: TextView
    private lateinit var tvFase: TextView
    private lateinit var tvHarga: TextView
    private lateinit var tvUbah: TextView
    private lateinit var grafik: GrafikHargaView
    private lateinit var tvKolam: TextView
    private lateinit var tvPunya: TextView
    private lateinit var tvJumlah: TextView
    private lateinit var seek: SeekBar
    private lateinit var btnAksi1: MaterialButton
    private lateinit var btnAksi2: MaterialButton
    private lateinit var tvHasil: TextView

    private var jumlah = 10

    private val handler = Handler(Looper.getMainLooper())
    private val lokal = Locale("in", "ID")
    private val formatAngka = NumberFormat.getIntegerInstance(lokal)
    private val hijau = Color.parseColor("#16C784")
    private val merah = Color.parseColor("#EA3943")

    private val mesin = object : Runnable {
        override fun run() {
            var berubah = false
            for (s in DataSaham.semua) {
                if (DataSaham.gerakkanHarga(s)) berubah = true
            }
            if (DataSaham.langkahBot()) berubah = true
            val kejadian = DataSaham.prosesDetik(this@WaranActivity, 1.5)
            if (berubah || kejadian != null) {
                DataSaham.simpan(this@WaranActivity)
            }
            if (kejadian != null) {
                Toast.makeText(
                    this@WaranActivity, kejadian, Toast.LENGTH_LONG
                ).show()
            }
            // Render tiap detak: hitung mundur waran harus
            // selalu segar walau tak ada transaksi.
            tampilkan()
            handler.postDelayed(this, 1500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DataSaham.muat(this)
        setContentView(R.layout.activity_waran)

        tvNama = findViewById(R.id.tvWaranNama)
        tvFase = findViewById(R.id.tvWaranFase)
        tvHarga = findViewById(R.id.tvWaranHarga)
        tvUbah = findViewById(R.id.tvWaranUbah)
        grafik = findViewById(R.id.grafikWaran)
        tvKolam = findViewById(R.id.tvWaranKolam)
        tvPunya = findViewById(R.id.tvWaranPunya)
        tvJumlah = findViewById(R.id.tvWaranJumlah)
        seek = findViewById(R.id.seekWaran)
        btnAksi1 = findViewById(R.id.btnWaranAksi1)
        btnAksi2 = findViewById(R.id.btnWaranAksi2)
        tvHasil = findViewById(R.id.tvWaranHasil)

        findViewById<TextView>(R.id.btnKembaliWaran)
            .setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnWaranKurang)
            .setOnClickListener {
                jumlah = maxOf(1, jumlah - 1)
                tampilkan()
            }
        findViewById<MaterialButton>(R.id.btnWaranTambah)
            .setOnClickListener {
                jumlah++
                tampilkan()
            }
        seek.setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    sb: SeekBar?, progress: Int, fromUser: Boolean
                ) {
                    if (fromUser) {
                        jumlah = maxOf(1, progress)
                        tvJumlah.text = "$jumlah lot"
                    }
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            }
        )
        btnAksi1.setOnClickListener {
            val pesan = if (DataSaham.waranFase ==
                DataSaham.FASE_PRAPESAN
            ) {
                DataSaham.praPesanWaran(this, jumlah)
            } else {
                DataSaham.beliWaranPemain(this, jumlah)
            }
            Toast.makeText(this, pesan, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        btnAksi2.setOnClickListener {
            val pesan = if (DataSaham.waranFase ==
                DataSaham.FASE_PRAPESAN
            ) {
                DataSaham.batalPraPesanWaran(this)
            } else {
                DataSaham.jualWaranPemain(this, jumlah)
            }
            Toast.makeText(this, pesan, Toast.LENGTH_LONG).show()
            tampilkan()
        }
        tampilkan()
    }

    override fun onResume() {
        super.onResume()
        handler.post(mesin)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(mesin)
    }

    private fun teksAngka(nilai: Long): String =
        formatAngka.format(nilai)

    private fun rp(nilai: Long): String =
        "Rp " + formatAngka.format(nilai)

    /** Sisa waktu fase berjalan sebagai m:ss (1 langkah
     *  pasar = 1,5 detik). */
    private fun sisaWaktu(): String {
        val dtk = (DataSaham.waranSisaLangkah * 1.5).toInt()
        return "%d:%02d".format(dtk / 60, dtk % 60)
    }

    private fun tampilkan() {
        val d = DataSaham
        tvNama.text = "⚡ ${d.waranNama} (${d.waranKode})"
        tvFase.text = if (d.waranFase == DataSaham.FASE_PRAPESAN) {
            "📝 PRA-PESAN IPO — perdagangan dibuka dalam " +
                sisaWaktu() + " • harga IPO " +
                rp(d.waranHargaIpo.toLong())
        } else {
            "⚡ PERDAGANGAN — berakhir dalam " + sisaWaktu() +
                " • IPO " + rp(d.waranHargaIpo.toLong())
        }
        tvHarga.text = rp(d.waranHarga.toLong())
        val ubah = if (d.waranHargaIpo > 0)
            (d.waranHarga - d.waranHargaIpo) * 100.0 /
                d.waranHargaIpo
        else 0.0
        tvUbah.text = (if (ubah >= 0) "▲ +" else "▼ ") +
            "%.2f".format(lokal, ubah) + "% dari harga IPO"
        tvUbah.setTextColor(if (ubah >= 0) hijau else merah)
        grafik.data = d.waranHistori.toList()
        grafik.naik = d.waranHarga >= d.waranHargaIpo
        tvKolam.text = "Float tersisa: " +
            teksAngka(d.waranPoolLot.toLong()) +
            " lot • Kas kolam waran: " + rp(d.waranPoolUang)

        val baris = StringBuilder()
        baris.append("Saldo kamu: ").append(rp(d.saldo))
        if (d.waranPraLot > 0) {
            baris.append("\nPra-pesan: ")
                .append(teksAngka(d.waranPraLot.toLong()))
                .append(" lot (")
                .append(rp(d.waranPraBayar))
                .append(" sudah dibayar) — diisi saat dagang dibuka.")
        }
        if (d.lotWaran > 0) {
            val nilai = d.lotWaran * 100L * d.waranHarga
            val pl = if (d.rataWaran > 0)
                (d.waranHarga - d.rataWaran) * 100.0 / d.rataWaran
            else 0.0
            baris.append("\nKamu memegang: ")
                .append(teksAngka(d.lotWaran.toLong()))
                .append(" lot • rata-rata ")
                .append(rp(d.rataWaran.toLong()))
                .append(" • nilai kini ").append(rp(nilai))
                .append(" (")
                .append(if (pl >= 0) "+" else "")
                .append("%.2f".format(lokal, pl)).append("%)")
        }
        tvPunya.text = baris.toString()

        // Panel pesan menyesuaikan fase.
        if (d.waranFase == DataSaham.FASE_PRAPESAN) {
            btnAksi1.text = "Pra-Pesan"
            btnAksi2.text = "Batalkan Pra-Pesan"
            btnAksi2.isEnabled = d.waranPraLot > 0
        } else {
            btnAksi1.text = "Beli"
            btnAksi2.text = "Jual"
            btnAksi2.isEnabled = d.lotWaran > 0
        }
        val hargaAcuan = if (d.waranFase == DataSaham.FASE_PRAPESAN)
            d.waranHargaIpo else d.waranHarga
        val maksSaldo = if (hargaAcuan > 0)
            (d.saldo / (hargaAcuan * 100L)).toInt() else 0
        val maks = maxOf(1, minOf(maksSaldo, d.waranPoolLot))
        if (jumlah > maks) jumlah = maks
        seek.max = maks
        if (seek.progress != jumlah) seek.progress = jumlah
        tvJumlah.text = "$jumlah lot"

        tvHasil.text = if (d.waranHasilTerakhir.isEmpty())
            "Belum ada waran yang berakhir."
        else "⌛ Babak lalu: " + d.waranHasilTerakhir
    }
}
