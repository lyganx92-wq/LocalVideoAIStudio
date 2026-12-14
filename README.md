# Local Video AI Studio

Aplikasi Android **Image-to-Video AI yang berjalan di HP sendiri**: tanpa server, akun, kredit, atau batas buatan.
Internet hanya dipakai untuk mengunduh model. Foto dan video tidak pernah dikirim ke mana pun.

Target: Vivo Y19s (Unisoc T612, RAM 4 GB, Android 15, ARM64). Minimum Android 11, CPU ARMv8.2 dengan dotprod dan fp16.

## Status (jujur)
| Bagian | Status |
|---|---|
| Logika inti (parameter, skrip, kamera, unduhan, riwayat) | 13 uji otomatis lulus |
| Jembatan Java ↔ C++ | diuji dengan mesin **tiruan** |
| Kompilasi Android (APK) | dilakukan di GitHub Actions |
| Inferensi model asli di x86 | job `uji-mesin`, hasilnya di halaman Releases |
| Berjalan di Vivo Y19s: kecepatan, RAM, mutu | **belum pernah diuji** |

## Yang bisa diharapkan
- Video sangat pendek (sekitar 1 detik, 8 frame, 256×256), gerakannya halus/kecil, hasil cenderung lembut.
- Perkiraan waktu beberapa menit sampai puluhan menit per video. Belum diukur.
- Gerakan kamera = geser/zoom/putar geometris pada foto, lalu digambar ulang AI.
- Gerakan objek, wajah, rambut, pakaian hanya lewat **prompt**: berpengaruh, tetapi tidak dijamin. Tidak ada kontrol pose per bagian tubuh.
- Makin besar intensitas gerak, makin jauh hasil dari foto asli (wajah bisa berubah).
- Model besar (Wan, LTX, SVD) tidak muat di RAM 4 GB. GPU Mali-G57 tidak dipakai; semua di CPU.
- Tidak ada upscaling atau interpolasi frame. Keluaran MP4 tanpa suara.

## Mendapatkan APK hanya dari HP
1. Buat akun di github.com (gratis), buka lewat Chrome.
2. Buat repositori baru, **Public**, centang "Add a README file".
3. **Add file → Upload files**, pilih `LocalVideoAIStudio.zip` (jangan diekstrak), lalu Commit.
4. **Add file → Create new file**, nama: `.github/workflows/build.yml`, tempel isi file `build-yml.txt`, lalu Commit.
5. Buka tab **Actions**, tunggu job `apk` berwarna hijau (perkiraan 10–25 menit).
6. Buka **Releases** (atau `https://github.com/NAMA/REPO/releases`), unduh `LocalVideoAIStudio.apk`.
7. Ketuk file APK, izinkan "Instal aplikasi tidak dikenal" untuk Chrome/File Manager, lalu pasang.

Job `uji-mesin` berjalan sesudahnya dan menambahkan `log-uji.txt` serta `hasil-uji-*.png` ke rilis.
Periksa dulu gambar itu **sebelum** mengunduh model 2,8 GB. Bila ada job merah, kirim tautan repositori atau isi log-nya.

Catatan: kunci tanda tangan APK disimpan di `signing/` agar versi baru bisa menimpa yang lama tanpa
menghapus model. Di repositori publik kunci itu terlihat semua orang, jadi pasang hanya APK dari rilis Anda sendiri.

## Pemakaian pertama
1. Siapkan minimal **4 GB** ruang kosong dan Wi-Fi.
2. Tab **Model → Unduh paket wajib** (sekitar 2,8 GB). Bisa dijeda dan dilanjutkan; tiap file diperiksa SHA-256.
3. Tab **Buat**: pilih foto, tulis prompt dalam bahasa Inggris, terapkan preset **Tes cepat**, Generate.
4. Bila berhasil, coba **Seimbang**. Video ada di tab **Galeri**; tombol Simpan memasukkannya ke Movies/LocalVideoAI.

## Saran untuk Vivo / Funtouch OS
- Pengaturan HP → Baterai → pemakaian daya latar belakang → izinkan untuk aplikasi ini (nama menu bisa sedikit beda).
- Tutup aplikasi lain, jangan di-charge sambil generate bila HP panas, biarkan "Hemat RAM" aktif.
- Bila gagal karena RAM: preset Tes cepat, resolusi 256×256, thread 4.

## Model dan lisensi
| Model | Ukuran | Lisensi |
|---|---|---|
| Stable Diffusion 1.5 Q8 (GGUF) | 1,76 GB | CreativeML OpenRAIL-M |
| AnimateDiff motion v1.5 | 836 MB | Apache-2.0 |
| LCM-LoRA SD1.5 | 135 MB | OpenRAIL++-M |
| TAESD | 10 MB | MIT |

Opsional: AnimateDiff v2 (Apache-2.0), AnimateLCM (lisensi bobot tidak dinyatakan).
Mesin: [stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp) dan ggml (MIT).
OpenRAIL melarang antara lain penggunaan untuk merugikan atau menipu orang dan konten yang mengeksploitasi anak.
Jangan membuat video orang lain tanpa izinnya.

## Struktur sumber
- `app/src/main/java/.../core/` logika Java murni, diuji di `app/src/test/`
- `app/src/main/java/.../` layar, unduhan, proses mesin `:engine`, encoder MP4
- `app/src/main/cpp/` jembatan JNI dan CMake
- `tools/fetch_engine.sh` mengambil mesin pada commit yang dipatok
- `ci/` uji jembatan (mesin tiruan) dan uji inferensi nyata

## Build di komputer
JDK 17, Android SDK 35, NDK 27.2.12479018, CMake 3.22.1, Gradle 8.11.1:
`sh tools/fetch_engine.sh && gradle assembleDebug`
