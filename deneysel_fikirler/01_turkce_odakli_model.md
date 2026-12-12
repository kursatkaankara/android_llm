# Model sadece Türkçe olsa küçülür mü?

**Soru:** Model şu an hem Türkçe hem İngilizce (ve başka diller) biliyor. Yalnızca Türkçe için
çalışacak hale getirilse boyutu küçülmez mi?

**Kısa cevap:** Biraz küçülür, en fazla ~%20. Çünkü dil bilgisi modelin içinde dillere göre
ayrılmış bölümler halinde durmuyor. Türkçeye odaklanmanın asıl kazancı boyut değil, hız ve kalite.

## Modelin içinde yer neye gidiyor? (ölçüldü)

Qwen2.5-1.5B-Instruct Q4_K_M, toplam 1059,9 MiB tensör:

| Kısım | Tür | Boyut | Pay |
|---|---|---|---|
| Çıkış tablosu (`output.weight`) | Q6_K | 182,6 MiB | %17,2 |
| Giriş kelime tablosu (`token_embd.weight`) | Q4_K | 125,2 MiB | %11,8 |
| Transformer katmanları ("beyin") | Q4_K / Q6_K | 752,1 MiB | %71,0 |

Kelime tablosu (giriş + çıkış) dile bağlı tek kısım ve modelin **%29**'u.

### Kelime tablosundaki 151.936 parçanın dağılımı (ölçüldü)

| Yazı sistemi | Parça | Pay |
|---|---|---|
| Latin harfli (TR, EN, diğer Latin alfabeli diller, rakam, noktalama) | 103.653 | %68,2 |
| Çince / Japonca / Korece | 31.163 | %20,5 |
| Kiril | 4.142 | %2,7 |
| Arap | 3.978 | %2,6 |
| Diğer yazı sistemleri | 7.532 | %5,0 |
| Tek bayt / yarım karakter | 1.448 | %1,0 |
| Özel (`<|...|>`) | 20 | %0,0 |

"Latin" grubu İspanyolca, Fransızca, Vietnamca gibi dilleri ve noktalamayı da içerdiği için
Türkçe + İngilizce için gereken parça sayısı bundan çok daha az.

### Tokenizer verimi (ölçüldü)

Aynı anlamdaki iki paragraf:

| Dil | Kelime | Token | Token / kelime |
|---|---|---|---|
| Türkçe | 25 | 56 | 2,24 |
| İngilizce | 27 | 30 | 1,11 |

Bu modelde Türkçe metin, İngilizceye göre yaklaşık **2 kat** fazla token tutuyor. Yani Türkçe
cevaplar yarı hızda akıyor ve aynı bağlama yarı uzunlukta sohbet sığıyor.

## Seçenekler

### 1. Kelime tablosunu budamak (yapılabilir)
- Türkçe + İngilizce için ~40 bin parça bırakılırsa kelime tablosu 308 MiB'tan ~81 MiB'a iner:
  **~225 MiB kazanç**, model 1,06 GB'tan ~0,84 GB'a.
- Çıkış tablosu her üretilen token'da baştan okunuyor. Token başına okunan ağırlık ~935 MiB'tan
  ~800 MiB'a iner; üretim bellek bant genişliğiyle sınırlı olduğu için **~%15 hız artışı**
  beklenir (tahmin).
- Türkçe ve İngilizcede kalite neredeyse aynı kalır. Qwen bayt düzeyinde BPE kullandığı için diğer
  dillerdeki metin de yine yazılabilir, ama çok daha fazla token'la.
- Zorluk: Standart bir araç yok. BPE birleştirme kuralları (merges) silinen parçalarla tutarlı
  olacak şekilde yeniden düzenlenmeli, ara parçalar korunmalı, sonuç dikkatle test edilmeli.

### 2. Transformer katmanlarını küçültmek (pratik değil)
- Her dile ayrılmış ağırlık yok; bilgi, mantık ve dil kuralları iç içe.
- Küçültmenin yolu budama (pruning) + güçlü GPU'larda Türkçe veriyle yeniden eğitim (distillation).
  Sonuç daha küçük ama daha zayıf bir model olur. Baştan daha küçük bir model seçmek daha mantıklı.

### 3. İngilizceyi çıkarmak (iyi fikir değil)
- Modelin bilgisinin büyük kısmı İngilizce ve Çince metinlerden geliyor; Türkçe cevap verirken de
  bu bilgiyi kullanıyor.
- Kod, sayılar ve teknik terimler de İngilizce parçaları kullanıyor.

### 4. Türkçeye özel tokenizer (en büyük kazanç, ama sonradan eklenemez)
- Türkçe için eğitilmiş 32–64 bin parçalık bir tokenizer'la Türkçe kelime başına muhtemelen
  1,3–1,5 token düşer: ~2 kat hızlı yazma, ~2 kat uzun sohbet, daha küçük kelime tablosu.
- Mevcut modele sonradan eklenemez; modelin baştan bu tokenizer'la eğitilmiş olması gerekir
  (bkz. [03_sifirdan_model_egitimi.md](03_sifirdan_model_egitimi.md)).

### 5. Türkçe kalitesi için ince ayar
- 1,5B model Türkçede hata yapıyor. Bilgisayardaki denemede "dezavantalar", "Gereçli" gibi bozuk
  kelimeler üretti.
- Türkçe verilerle ince ayar (fine-tuning, örn. LoRA) boyutu değiştirmez ama Türkçeyi düzeltebilir.

## Boyut için başka yollar
- Daha sıkı sıkıştırma (Q3 düzeyi): yaklaşık 0,8–0,9 GB (tahmin). Kalite düşer; küçük modellerde
  bu düşüş daha çok hissedilir.
- Daha küçük model (Qwen2.5-0.5B, ~0,5 GB): Türkçe kalitesi belirgin şekilde zayıf.
- Türkçeye özel eğitilmiş küçük modeller: boyut, lisans ve Türkçe kalitesi açısından
  karşılaştırılmaları gerekir.
