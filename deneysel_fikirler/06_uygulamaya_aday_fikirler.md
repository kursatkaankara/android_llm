# Uygulamaya aday fikirler ve referans ölçümler

Sohbetlerden çıkan, uygulamaya en yakın ve somut fikirler. Hiçbiri henüz uygulanmadı.

## 1. Düşük bellek modu
- **Ne:** llama.cpp'nin ağırlıkları hız için RAM'de yeniden düzenlemesini (repack) kapatmak:
  `llama_model_params.use_extra_bufts = false`. Ağırlıklar mmap ile dosyada (APK'da) kalır; Android
  bellek sıkışınca bu sayfaları geri alıp sonra yeniden okuyabilir.
- **Neden:** Varsayılan modda ~950 MiB ağırlık anonim RAM'e kopyalanıyor (aşağıdaki ölçümler).
  Bu bellek geri alınamaz; RAM'i az telefonlarda Android uygulamayı kapatabilir.
- **Bedeli:** Daha yavaş, özellikle uzun mesajların işlenmesinde. Telefonda ölçülmesi gerekir.
- **Nerede:** `app/src/main/cpp/llm_engine.cpp` → `Model::load_impl`; ayar olarak
  `data/Settings.kt` ve Ayarlar ekranı.

## 2. Zayıf telefonlar için küçük modelli APK
- Qwen2.5-0.5B-Instruct (Q4_K_M, ~0,5 GB) gömülü üçüncü bir APK; 3–4 GB RAM'li telefonlar için.
- Türkçe kalitesi belirgin şekilde zayıf; kullanıcıya açıkça söylenmeli.
- **Nerede:** `.github/workflows/android.yml` içindeki modelli derleme adımının bir kopyası.

## 3. Kalıcı hafıza (basit RAG)
- Sohbetlerden önemli bilgiler (isimler, tercihler, notlar) yerel bir veritabanına yazılır;
  yeni bir soruda ilgili kayıtlar bulunup sistem istemine eklenir.
- Başlangıç için gömme (embedding) modeli bile gerekmez: SQLite FTS ile anahtar kelime araması.
  Sonra küçük bir gömme modeliyle anlamsal aramaya geçilebilir.
- Eğitim gerektirmez; internet gerektirmez.
- Bkz. [04_alternatif_mimari_cekirdek_hafiza_uyku.md](04_alternatif_mimari_cekirdek_hafiza_uyku.md).

## 4. Kelime tablosunu budamak
- Türkçe + İngilizce için ~40 bin parça: ~225 MiB küçülme, ~%15 hız artışı (tahmin).
- Ayrıntı ve riskler: [01_turkce_odakli_model.md](01_turkce_odakli_model.md).

## 5. Gemma 3n'i denemek
- Mimarisi telefon için tasarlanmış: katman başına kelime tabloları (PLE) depolamada kalabiliyor.
  Uygulamadaki llama.cpp sürümü `gemma3n` mimarisini destekliyor.
- Karşılaştırılacaklar: Türkçe kalitesi, telefondaki RAM kullanımı, hız.
- **Lisans:** Gemma kullanım şartları (Apache-2.0 değil); APK içinde dağıtmadan önce okunmalı.

## Referans ölçümler

Qwen2.5-1.5B-Instruct Q4_K_M, uygulamanın motoru, x86-64 bilgisayar, mmap açık, 4 iş parçacığı,
256 parti boyutu (ölçüm yöntemi için [README.md](README.md)).

### Bellek

| Kalem | Boyut |
|---|---|
| Yeniden düzenlenmiş ağırlıklar (anonim RAM) | 950,7 MiB |
| Dosyadan eşlenmiş giriş kelime tablosu (geri alınabilir) | 125,2 MiB |
| KV önbelleği — 2048 / 4096 / 8192 / 32768 bağlam | 56 / 112 / 224 / 896 MiB |
| Hesaplama tamponu — 2048 / 4096 / 8192 / 32768 bağlam | 156,9 / 157,9 / 159,9 / 171,9 MiB |
| Toplam süreç belleği (RSS), 4096 bağlam, üretimden sonra | ~2013 MiB (1127 MiB anonim + 885 MiB dosya) |

- Bu bilgisayarda yeniden düzenlemeyi Intel AMX yaptı. ARM telefonlarda aynı işi llama.cpp'nin
  `CPU_REPACK` tamponu yapar: dotprod destekli işlemcilerde (ARMv8.2+, neredeyse tüm güncel
  telefonlar) Q4_K ve Q6_K ağırlıklar yeniden düzenlenir
  (`ggml/src/ggml-cpu/repack.cpp`, `ggml_repack_get_optimal_repack_type`).
- Telefonda varsayılan ayarlarla beklenen toplam: ~1,4–1,5 GB (arayüz dahil, tahmin).

### Hız (bilgisayarda, telefonla doğrudan karşılaştırılamaz)
- Üretim: ~15–17 token/sn. İstem işleme: ~210–300 token/sn (64 token'lık kısa istemle).

### Telefon için hız tahminleri (ölçülmedi)

| Telefon sınıfı | Yanıt yazma | Türkçe kelime/sn |
|---|---|---|
| Amiral gemisi (Snapdragon 8 Gen 2/3, Dimensity 9200+) | ~15–25 token/sn | ~7–11 |
| Orta segment (Snapdragon 7 serisi, Dimensity 7000/8000) | ~8–15 token/sn | ~4–7 |
| Giriş seviyesi / eski | ~3–7 token/sn | ~1,5–3 |

### Bir düzeltme notu
APK içindeki modelin 64 bayt hizalanması (v1.0.2'deki düzeltme), modelin dosyadan eşlenebilmesini
garanti ediyor. Ama ARM'da ağırlıkların çoğu zaten yeniden düzenlenip RAM'e kopyalandığı için bu
düzeltmenin etkisi giriş kelime tablosu ve yükleme süresiyle sınırlı. Düşük bellek modu (madde 1)
açılırsa hizalama çok daha önemli hale gelir.
