# StockNext

**StockNext** adalah aplikasi Android simulasi perdagangan saham bergaya Stockbit — sepenuhnya **offline dan lokal**. Tidak ada data pasar asli, tidak ada uang sungguhan: seluruh pasar hidup dari arus order para pesertanya sendiri.

Kamu mulai dengan saldo **Rp 100.000.000** dan peringkat **#101 dari 201 peserta**, lalu berdagang melawan 200 bot pedagang dan 10 bot market maker dalam pasar yang tidak pernah benar-benar berhenti — bahkan saat aplikasinya ditutup.

---

## Saham yang diperdagangkan

| Kode | Nama | Harga awal | Float kolam |
|------|------|-----------:|------------:|
| BBCA | PT Bank Central Asia Tbk. | Rp 9.875 | 15.000 lot |
| BUMI | PT Bumi Resources Tbk. | Rp 150 | 600.000 lot |
| SPCX | Space Exploration Technologies Corp. | Rp 25.000 | 20.000 lot |
| SNXT | StockNext Tbk. | Rp 2.500 | 100.000 lot |

**SNXT adalah saham milik StockNext sendiri** — satu-satunya saham tempat kas StockNext ikut berdagang (lihat *StockNext si bankir* di bawah).

Selain itu ada **WARAN**: saham efemeral bernama acak yang terus berganti — 1 menit fase prapesan (IPO), 10 menit perdagangan melawan kolamnya sendiri yang dangkal, lalu kedaluwarsa dan semua posisi dicairkan tunai. Babak baru langsung dimulai.

## Cara pasar bekerja

- **Harga murni arus order.** Harga hanya bergerak karena ketidakseimbangan beli/jual terhadap kolam publik, diskalakan kedalaman pasar tiap saham. Berita pasar **tidak pernah** menggerakkan harga — berita hanya menggeser keberanian bot.
- **Kas kolam per saham, mulai dari NOL.** Setiap saham punya kas kolamnya sendiri yang terisi hanya dari pembelian ke kolam itu, persis seperti waran saat pertama kali buka. Awal permainan karenanya selalu fase *beli-beli* dulu; penjualan ke kolam baru bisa dibayar sesudah kas saham itu terkumpul. Jual-beli antar peserta tidak pernah butuh kas kolam.
- **Pencocokan antar peserta.** Order beli dan jual bot dicocokkan satu sama lain pada harga berjalan (kena fee 0,25% per sisi); sisanya mengisi ke kolam publik yang lot dan kasnya terbatas — saham benar-benar bisa **STOK HABIS** atau **KAS HABIS**.
- **Batas harian ARA +999% / ARB −80%** dari harga penutupan sebelumnya.
- **Jam tutup:** pasar berjalan dalam sesi 12 jam diselingi tutup 1 jam. Saat tutup, saham reguler membeku (waran tetap jalan); saat buka lagi, pita harian dijangkar ulang dari harga terakhir.
- **Waktu kalender:** ketidakhadiran ≥ 2 menit disimulasikan ulang langkah demi langkah (dengan laporan *"Selama Kamu Pergi"* saat kembali), jadi pasar tetap hidup walau aplikasi ditutup berjam-jam.

## Para bot

- **200 bot pedagang** dengan empat gaya: **ACAK**, **MOMENTUM**, **VALUE**, dan **KONSERVATIF** — masing-masing dengan psikologi FOMO, tekanan kas menganggur (*GELISAH*: makin lama tidak membeli, makin gatal), manajemen risiko (cut loss, take profit, trailing stop), dan ukuran order bertahap.
- **10 Bot Maker** (market maker): petugas pasar berkutipan dua arah agar pasar tidak sepi. Mereka tidak masuk peringkat, tidak bisa bangkrut, tidak berutang, dan keuntungannya disapu kembali ke kolam — modalnya dibatasi supaya tidak bisa serakah.
- Bot yang kekayaan bersihnya runtuh masuk **masa tenggang 300 langkah** sebelum dinyatakan gugur; yang gugur tercatat di **Riwayat Bot Gugur** dan mengantre untuk **bangkit kembali** sebagai peminjam StockNext.

## StockNext si bankir

Akun rumah **StockNext** tidak ikut peringkat. Ia hidup dari **biaya admin penjualan** (3%, atau 1% bila total aset penjual di atas Rp 1 miliar) dan memutar kasnya untuk pasar:

- **Pinjaman bot** — bot yang kehabisan kas saat sinyal belinya kuat boleh meminjam dari StockNext (pokok maks. Rp 300 juta, tenor 12–120 cicilan, bunga 1–5% per cicilan). Paling banyak **60 peminjam** bersamaan. Gagal bayar menambah denda 5%; pada kegagalan ke-5 pinjamannya **direstrukturisasi** sekali, dan 10 kegagalan beruntun berarti **likuidasi**. Di hari pasar ambruk (rata-rata ≤ −15%), semua cicilan **dimoratorium**.
- **Kebangkitan bot gugur** — bot mati dibangkitkan dengan pinjaman StockNext berbunga ringan.
- **Subsidi modal (hibah)** — berkala, 10% kas StockNext dibagikan sebagai modal hibah ke bot-bot paling tipis kasnya.
- **Dividen** — setiap pergantian hari, tiap saham membagikan 0,2% dari nilai posisi ke semua pemegangnya, dibayar dari kas kolam saham itu sendiri.
- **Investasi antar bot** — bot kaya dapat mendanai bot miskin dengan skema bagi hasil 30% dari keuntungan di atas patokan.
- **Dagang SNXT** — kas StockNext (kas yang sama dengan kas pinjaman) ikut membeli sahamnya sendiri, dibatasi paling banyak 30% dari kekayaan rumah supaya kas pinjaman tidak pernah kering; untung ≥ 20% dipanen.

Pemain juga bisa **meminjam dari bank** dengan skor kredit (mulai 700): rajin membayar menaikkan plafon dan menurunkan bunga; 10 tunggakan beruntun berarti penyitaan.

## Fitur aplikasi

- Menu aset berupa kartu geser per saham (lencana, harga, perubahan harian, sisa stok & kas kolam).
- Halaman detail saham satu layar tanpa gulir: **grafik harga Canvas native** (tanpa library tambahan), panel order BELI/JUAL dengan mode Lot/Uang dan penggeser per-seribu.
- Papan peringkat 201 peserta (tampil 50 teratas + posisimu), halaman Riwayat Bot Gugur, halaman StockNext (kas, peminjam, catatan pinjaman/hibah/restrukturisasi), dan halaman Waran khusus.
- Layar memuat saat membuka aplikasi setelah lama pergi — simulasi pengejaran berjalan di latar, bukan aplikasi membeku.
- Tema gelap navy dengan aksen hijau/merah khas aplikasi saham.

## Teknologi

- **Kotlin** untuk Android (minSdk 26, targetSdk 34), satu modul, package `com.ikram.myapp`.
- **Tanpa library grafik/pihak ketiga** — grafik digambar manual dengan Canvas; hanya AppCompat dan Material bawaan proyek.
- Seluruh keadaan pasar tersimpan lokal (SharedPreferences) dan semua aliran uang adalah perpindahan yang terkonservasi persis — tidak ada rupiah yang tercipta atau lenyap di tengah permainan.

## Menjalankan

Buka folder proyek ini di Android Studio atau CodeAssist, lalu build modul `app` seperti proyek Android biasa. Tidak perlu API key, server, atau koneksi internet.

---

*StockNext adalah permainan simulasi. Bukan data pasar asli, bukan saran investasi, dan tidak terhubung ke bursa mana pun.*
