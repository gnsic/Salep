# Salep

Android 8 ve üzeri için Türkçe, çevrimdışı video düzenleyici.

**[Salep 1.0 APK’yı indir](https://raw.githubusercontent.com/gnsic/Salep/refs/tags/v1.0/apk/Salep.apk)** · [Ekran görüntüsü](docs/salep.png)

Klipleri bölebilir, kırpabilir ve sıralayabilirsin. Hızı, kadrajı ve renkleri ayarlayabilir, metin ve müzik ekleyebilirsin.

## Kullanım

**Yeni proje** ile videoları seç. Zaman çizelgesinde bir klibe dokun, araçlardan birini seç ve değişikliği ✓ ile uygula. İki parmakla zaman çizelgesini yakınlaştırabilirsin. **Dışa aktar** ile ayrı bir video kaydet.

Taslaklar kaynak dosyalara başvurur. Dosyaları taşımak veya silmek taslağın açılmasını engelleyebilir. Uygulamayı kaldırmak yerel taslakları siler. Android 10 ve üzerinde yeni videolar `Movies/Salep` klasörüne yazılır. Android 8 ve 9’da konumu sistem dosya seçicisinden seçersin.

## Derleme

JDK 17 ve Android SDK 36 ile `./gradlew assembleDebug` komutunu çalıştır. Çıktı `app/build/outputs/apk/debug/app-debug.apk` konumuna yazılır. Yayın anahtarı kaynak koduna dahil değildir.

## Örnek video

Yörünge, [NASA Johnson Space Center, Earth Science and Remote Sensing Unit](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/) arşivinden kırpılmış, hızlandırılmış ve renkleri düzenlenmiş üç kesit içerir. Görüntüler ISS mürettebatı tarafından çekilmiştir.

- [Aurora Borealis from Canada to Central U.S.](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#uscoastaurora_iss_20120208_2)
- [European City Lights](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#europecitylights_iss_20120414)
- [Aurora Australis 1](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#aurora_iss_20110917)
