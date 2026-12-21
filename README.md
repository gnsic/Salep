# Salep

Android 8 ve üzeri için Türkçe, çevrimdışı video düzenleyici.

**[Salep 1.1 APK’yı indir](https://raw.githubusercontent.com/gnsic/Salep/refs/tags/v1.1/apk/Salep.apk)** · [Ekran görüntüsü](docs/salep.png)

1.0 kullanıyorsan uygulamayı kaldırmadan güncelle. Eski taslakların ve metinlerin korunur.

## Kullanım

**Yeni proje** ile videoları seç veya **Yörünge** örneğini aç. Zaman çizelgesinde bir klibe dokun, düzenle ve ✓ ile uygula. İki parmakla zaman çizelgesini yakınlaştırabilirsin.

- **Kırp** bölümünde iki tutamacı sürükle. Oklarla birer kare ilerle veya **Burada** ile oynatma çizgisini sınır olarak seç.
- **Metin** bölümünde + ile aynı klibe birden fazla yazı ekle. **Süre** ile görünme aralığını seç. **Konum** açıkken yazıyı görüntü üzerinde sürükle.
- **Kadraj → Hareket** altında başlangıç ve bitiş kadrajlarını ayarla. **Geçiş** ile klipler arasına, videonun başına veya sonuna siyah ya da beyaz geçiş ekle.
- **Dışa aktar** ile ayrı bir MP4 kaydet. H.264 ve destekli cihazlarda HEVC kullanabilirsin. Bit hızını elle seçtiğinde tahmini dosya boyutu gösterilir. Gerçek boyut görüntüye ve cihazın kodlayıcısına bağlıdır.

Klipleri bölebilir, kopyalayabilir ve sıralayabilirsin. Hız, renk, ses düzeyi ve müzik ayarları da klip araçlarının yanında.

Taslaklar kaynak dosyalara başvurur. Dosyaları taşımak veya silmek taslağın açılmasını engelleyebilir. Uygulamayı kaldırmak yerel taslakları siler. Android 10 ve üzerinde yeni videolar `Movies/Salep` klasörüne yazılır. Android 8 ve 9’da konumu sistem dosya seçicisinden seçersin.

## Derleme

JDK 17 ve Android SDK 36 ile `./gradlew assembleDebug` komutunu çalıştır. Çıktı `app/build/outputs/apk/debug/app-debug.apk` konumuna yazılır. Yayın anahtarı kaynak koduna dahil değildir.

## Örnek video

Yörünge, [NASA Johnson Space Center, Earth Science and Remote Sensing Unit](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/) arşivinden kırpılmış, hızlandırılmış ve renkleri düzenlenmiş üç kesit içerir. Görüntüler ISS mürettebatı tarafından çekilmiştir.

- [Aurora Borealis from Canada to Central U.S.](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#uscoastaurora_iss_20120208_2)
- [European City Lights](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#europecitylights_iss_20120414)
- [Aurora Australis 1](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#aurora_iss_20110917)
