# Sıfırdan kendi modelini eğitmek

**Beklenti:** Sıfırdan eğitilen bir model, uygulamadaki Qwen'i büyük ihtimalle geçemez. Qwen2.5
yaklaşık 18 trilyon token ile eğitildi; bu milyonlarca dolarlık bir iş. Sıfırdan eğitim şu durumlarda
anlamlı:

- Öğrenmek için.
- Türkçeye özel bir tokenizer istendiğinde (~2 kat hız, bkz. [01_turkce_odakli_model.md](01_turkce_odakli_model.md)).
- Dar bir konuda çalışan küçük, özel amaçlı bir model için.

## Aşamalar

### 1. Veri toplama ve temizleme (emeğin çoğu burada)
- **Kaynaklar:** FineWeb-2 Türkçe kısmı, Vikipedi, haber siteleri, forumlar. Kitaplarda telif
  hakkına dikkat.
- **Temizleme:** Tekrar eden sayfaları silmek, spam ve kalitesiz metni ayıklamak, kişisel bilgileri
  temizlemek.
- **Türkçe veri sınırlı:** FineWeb-2-HQ'nun Türkçe kısmı yaklaşık 30 GB metin; İngilizce FineWeb
  ise 15 trilyon token. Çözüm: Türkçe verinin üzerinden birkaç tur geçmek (4 tura kadar kayıp
  küçük) ve biraz İngilizce + kod karıştırmak. Karışım akıl yürütmeye de yardım eder.

### 2. Tokenizer eğitimi
- Türkçe metinle 32–64 bin parçalık bir BPE tokenizer.
- Kazançlar: Türkçe kelime başına 2,2 yerine muhtemelen 1,3–1,5 token; daha küçük kelime tablosu
  (Qwen'de kelime tablosu modelin %29'u).

### 3. Mimari seçimi
- Standart "decoder-only" transformer, Llama tipi: RMSNorm, RoPE, SwiGLU, GQA, paylaşılan
  giriş/çıkış tablosu.
- **İpucu:** llama.cpp'nin desteklediği bir mimari (örn. Llama) seçilirse model bu uygulamada kod
  değiştirmeden çalışır.

### 4. Ön eğitim (pretraining)
Gereken hesap kabaca `6 × parametre sayısı × token sayısı` FLOP.

| Hedef | Boyut | Veri | Donanım ve süre | Maliyet | Sonuç |
|---|---|---|---|---|---|
| Öğrenmek | ~100M | ~3 milyar token | Tek RTX 4090, yarım–1 gün | Elektrik | Akıcı ama bilgisiz Türkçe |
| Küçük asistan | ~560M | ~11 milyar token | 8×H100, ~4 saat | ~100 $ | Basit sohbet, sık hata |
| Daha iyi | ~1,9B | ~38 milyar token | 8×H100, ~33 saat | ~800 $ | Hâlâ Qwen 1.5B'nin gerisinde |
| Ciddi model | 1–2B | 1 trilyon+ token | Binlerce GPU-saat | 20–50 bin $+ | Türkçe veri tek başına yetmez |

- 100 $ ve 800 $ satırları Karpathy'nin nanochat projesinden (İngilizce veriyle).
- Son satırın maliyetine deneme-yanılma dahil; ilk eğitim neredeyse hiçbir zaman tek seferde doğru gitmez.

### 5. Sohbet eğitimi (SFT)
- Ön eğitimden çıkan model yalnızca metni devam ettirir; soru-cevap için binlerce–yüz binlerce
  Türkçe sohbet örneği gerekir.
- Kaynaklar: çeviri veri setleri, elle yazılmış örnekler, büyük bir modelle üretilmiş sentetik veri.
  **Lisansa dikkat:** bazı modellerin lisansı, çıktılarıyla rakip model eğitmeyi yasaklıyor.
- İsteğe bağlı: tercih eğitimi (DPO).

### 6. Değerlendirme
TurkishMMLU gibi hazır testler ve kendi hazırlanan sorular.

### 7. Telefona taşıma
1. llama.cpp'nin `convert_hf_to_gguf.py` aracıyla GGUF'a çevirmek.
2. Q4_K_M ile sıkıştırmak (`llama-quantize`).
3. Uygulamada **GGUF modeli içe aktar** ile yüklemek.

## Nereden başlamalı
- **nanochat** ile başlamak: tokenizer eğitiminden sohbet arayüzüne kadar bütün hattı tek bir
  script'le çalıştırıyor. Önce olduğu gibi (İngilizce) çalıştırıp sonra veriyi Türkçeyle değiştirmek.
- **GPU kiralamak:** 8×H100 bulutta yaklaşık saati 24 $.
- **Hedef iyi bir Türkçe asistansa:** hazır bir modele Türkçe ince ayar (LoRA ile fine-tuning) tek
  GPU'da birkaç saat sürer ve çoğu zaman sıfırdan eğitimden çok daha iyi sonuç verir.

## Kaynaklar
- [Introducing nanochat: The best ChatGPT that $100 can buy (GitHub)](https://github.com/karpathy/nanochat/discussions/1)
- [nanochat d20 model kartı (Hugging Face)](https://huggingface.co/richardprobe/nanochat)
- [Simon Willison: nanochat](https://simonwillison.net/2025/Oct/13/nanochat)
- [Educative: Karpathy's NanoChat](https://www.educative.io/newsletter/artificial-intelligence/nanochat)
- [FineWeb-2-HQ Türkçe veri boyutu (Hugging Face)](https://huggingface.co/datasets/flexitok/training_data/tree/main/tur_Latn)
