# Deneysel fikirler

Bu klasör, uygulama geliştirilirken yapılan sohbetlerden çıkan fikirleri, ölçümleri ve araştırma
notlarını saklar. Buradakiler **uygulamada yok**; ileride denemek ya da üzerine düşünmek için not
olarak tutuluyor.

| Dosya | Konu |
|---|---|
| [01_turkce_odakli_model.md](01_turkce_odakli_model.md) | Model sadece Türkçe olsa küçülür mü? Modelin içinde yer neye gidiyor, tokenizer verimi |
| [02_agirliklar_depolamada_ve_babil_kutuphanesi.md](02_agirliklar_depolamada_ve_babil_kutuphanesi.md) | Ağırlıkları RAM yerine depolamada tutmak; hesaplamak yerine "doğru konumu bulmak" |
| [03_sifirdan_model_egitimi.md](03_sifirdan_model_egitimi.md) | Sıfırdan kendi modelini eğitmek: aşamalar, maliyet, nereden başlanır |
| [04_alternatif_mimari_cekirdek_hafiza_uyku.md](04_alternatif_mimari_cekirdek_hafiza_uyku.md) | Beyinden esinlenen alternatif mimari: düşünme çekirdeği + hafıza + uyku |
| [05_beyinde_yerel_ogrenme.md](05_beyinde_yerel_ogrenme.md) | Beyin yerel kurallarla nasıl öğreniyor? Bilinenler ve bilinmeyenler |
| [06_uygulamaya_aday_fikirler.md](06_uygulamaya_aday_fikirler.md) | Uygulamaya en yakın, somut fikirler ve referans ölçümler |

## Ölçümler hakkında

Dosyalardaki "ölçüldü" diye geçen rakamlar şöyle elde edildi:

- Model: `LocalLLM-1.0.2-with-model.apk` içindeki Qwen2.5-1.5B-Instruct (Q4_K_M) GGUF dosyası,
  APK'dan olduğu gibi çıkarıldı.
- Bellek ve hız: Uygulamanın kendi C++ motoru (`app/src/main/cpp/llm_engine.cpp`), llama.cpp `b13209`
  ile bir Linux bilgisayarda (x86-64, 4 çekirdek) uygulamanın varsayılan ayarlarıyla çalıştırıldı:
  4096 bağlam, 4 iş parçacığı, 256 parti boyutu, mmap açık.
- Model içi dağılım ve kelime tablosu analizi: llama.cpp'nin `gguf-py` kütüphanesiyle GGUF dosyası okundu.

Telefonda ölçüm yapılmadı. Telefonla ilgili hız rakamları tahmindir ve öyle işaretlenmiştir.
