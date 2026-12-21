# Salep

Android 8 ve üzeri için Türkçe, çevrimdışı video düzenleyici.

**[Salep 1.4 APK’yı indir](https://raw.githubusercontent.com/gnsic/Salep/refs/tags/v1.4/apk/Salep.apk)** · [Ekran görüntüsü](docs/salep.png)

Önceki sürümü kaldırmadan APK’yı açıp **Güncelle** seçeneğine dokun. Böylece taslakların korunur.

## Kullanım

**Yeni proje** ile videoları seç veya **Yörünge** örneğini aç. Zaman çizelgesinde bir klibe dokun, düzenle ve ✓ ile uygula. İki parmakla zaman çizelgesini yakınlaştırabilirsin.

- **Katman** ile video, görsel, metin veya ses ekle. Sabit bir katman sınırı yok. Salep, parçanın tamamı için uygun bir boşluk bulursa o satırı kullanır. Gerekirse yeni bir satır açar. Ana video projenin süresini belirler.
- Şeride dokunarak katmanı seç. Başlangıcını değiştirmek için yatay sürükle veya **Zaman** aracını aç. Satırlar arasında dikey kaydır.
- Çift ok düğmesiyle aynı türdeki satırların sırasını değiştir. Aynı satırdaki parçaları üst üste getirmek için önce birini seçip **Parçayı yeni satıra al** seçeneğine dokun.
- **Görsel** ve **metin** katmanlarını önizlemede taşı, iki parmakla boyutlandır. **Süre** ile görünme aralığını, **Yerleşim** ile konumu ve opaklığı ayarla. Yazıyı, rengini ve zeminini değiştirmek için **Metin** aracını aç.
- **Ses** katmanında **Kırp → Kaynak** ile ses dosyasının istediğin bölümünü seç. **Ses** ile düzeyi ve açılıp kısılma sürelerini ayarla. Üst videolar sessiz başlar.
- **Klibin metinleri → Metni katmana taşı** ile eski bir yazıyı bağımsız düzenleyebilirsin. Arka plan müziği için **Sesi katmana taşı** seçeneğini kullan. Şarkı tekrarlanıyorsa önce **Bir kez çal** seç.
- **Kadraj → Hareket** altında başlangıç ve bitiş kadrajlarını ayarla. **Geçiş** ile klipler arasına, videonun başına veya sonuna siyah ya da beyaz geçiş ekle.
- **Dışa aktar** ile ayrı bir MP4 kaydet. H.264 ve destekli cihazlarda HEVC kullanabilirsin. Bit hızını elle seçtiğinde tahmini dosya boyutu gösterilir. Gerçek boyut görüntüye ve cihazın kodlayıcısına bağlıdır.

Klipleri bölebilir, kopyalayabilir ve sıralayabilirsin. Hız, renk, ses düzeyi ve müzik ayarları da klip araçlarının yanında.

Aynı anda oynatılabilecek veya dışa aktarılabilecek video ve ses sayısı telefonun belleğine ve medya çözücülerine bağlıdır. Gizlediğin görüntüler ve kapattığın sesler dışa aktarılan videoya dahil edilmez.

Taslaklar kaynak dosyalara başvurur. Dosyaları taşımak veya silmek taslağın açılmasını engelleyebilir. Uygulamayı kaldırmak yerel taslakları siler. Android 10 ve üzerinde yeni videolar `Movies/Salep` klasörüne yazılır. Android 8 ve 9’da konumu sistem dosya seçicisinden seçersin.

## Derleme

JDK 17 ve Android SDK 36 ile `./gradlew assembleDebug` komutunu çalıştır. Çıktı `app/build/outputs/apk/debug/app-debug.apk` konumuna yazılır. Yayın anahtarı kaynak koduna dahil değildir.

## Örnek video

Yörünge, [NASA Johnson Space Center, Earth Science and Remote Sensing Unit](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/) arşivinden kırpılmış, hızlandırılmış ve renkleri düzenlenmiş üç kesit içerir. Görsel katmanı aynı görüntülerden alınmıştır. Kısa müzik örnek proje için oluşturulmuştur. Görüntüler ISS mürettebatı tarafından çekilmiştir.

- [Aurora Borealis from Canada to Central U.S.](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#uscoastaurora_iss_20120208_2)
- [European City Lights](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#europecitylights_iss_20120414)
- [Aurora Australis 1](https://eol.jsc.nasa.gov/BeyondThePhotography/CrewEarthObservationsVideos/#aurora_iss_20110917)
