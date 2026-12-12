# Alternatif mimari: Çekirdek + Hafıza + Uyku

**Soru:** İnsan beyni trilyonlarca kelimelik eğitim olmadan cevap verebiliyor. LLM'e alternatif bir
mimari nasıl olurdu?

> Bu bir düşünce deneyidir. Parçaların her biri ayrı ayrı araştırılıyor, ama bir bütün olarak
> çalıştığı gösterilmiş değil.

## Önce varsayımı düzeltmek: beyin eğitimi atlamıyor

| | İnsan beyni | Qwen2.5-1.5B |
|---|---|---|
| Bağlantı / parametre | ~100 trilyon sinaps | 1,5 milyar parametre |
| Aynı anda çalışan kısım | Küçük bir kısmı (seyrek) | Her token'da tamamı |
| Gördüğü dil verisi | 13 yaşına kadar 100 milyondan az kelime | 18 trilyon token |
| Öğrenme | Her an, bazen tek seferde | Eğitimden sonra donuk |
| Enerji | ~20 W | Telefonda birkaç W; eğitimi binlerce GPU |

Üç ders:
1. **Beyin küçük değil, büyük ama seyrek.** Modelden on binlerce kat fazla bağlantı, ama her an çok azı çalışıyor.
2. **Dil verisi az, dünya verisi çok.** Yann LeCun'un hesabına göre 4 yaşındaki bir çocuk gözleriyle,
   en büyük LLM'lerin okuduğu metin kadar veri görmüş oluyor. Dil bu dünya bilgisinin üstüne oturuyor.
3. **Hazır gelen bilgi değil, öğrenme kuralı.** İnsan genomu ~750 MB bilgi (tesadüfen bizim model
   dosyasıyla aynı boyutta). 100 trilyon sinapsı tek tek kodlayamaz; içinde beynin nasıl kurulacağı
   ve nasıl öğreneceği yazılı.

Sonuç: Alternatif mimari "her şeyi bilen" değil, **iyi öğrenen** bir model olmalı.

## Tasarım

```
Girdi (Türkçe metin, ses, kamera)
   │  ince dil katmanı (dile özel, küçük)
   ▼
DÜŞÜNME ÇEKİRDEĞİ  — RAM'de, küçük (~100–300M)
   kavramlarla çalışır, kelimelerle değil
   kolay soruda 1 tur, zor soruda 50 tur döner
   │ adres hesaplar            ▲ birkaç kayıt döner
   ▼                           │
HAFIZA — depolamada, GB'larca, seyrek arama
   olaylar, bilgiler, kullanıcının söyledikleri
   anında yazılır, eğitim gerekmez
   │
   └─ gece şarjdayken "uyku": sık kullanılanı çekirdeğe sindir
```

### İlkeler
1. **Dil en üstte, temelde değil.** Çekirdek kavramlarla düşünür; Türkçe ya da İngilizce yalnızca
   giriş-çıkıştaki ince bir katman. "Sadece Türkçe" isteği burada doğal olarak gerçekleşir: dil
   katmanı değişir, düşünce aynı kalır.
2. **Bilgi ile düşünme ayrılır.** Bugünkü LLM'de ikisi aynı ağırlıklarda iç içe (her token için
   ~935 MiB okunuyor). Burada bilgi depolamadaki büyük hafızada; çekirdek RAM'de ve yalnızca birkaç
   kayıt çekiyor. Babil Kütüphanesi paradoksunun çözümü: içerik hesaplanmaz, **adres** hesaplanır.
3. **Hesaplama ihtiyaç kadar.** LLM "merhaba"ya da integral sorusuna da aynı hesabı harcar. Döngülü
   çekirdek kendinden emin olana kadar döner.
4. **Her an öğrenir.** "Kızımın adı Elif" denince bilgi anında hafızaya yazılır. Beyindeki
   hipokampusun işi: hızlı, tek seferde kayıt.
5. **"Uyku" ile pekiştirir.** Telefon gece şarjdayken hafızadaki kayıtlar tekrar oynatılır, sık
   kullanılanlar yavaşça çekirdeğin ağırlıklarına sindirilir. Eski kayıtlar da tekrar oynatıldığı
   için eski bilgi unutulmaz (tamamlayıcı öğrenme sistemleri teorisi).
6. **Seyrek ve olay güdümlü.** Binlerce küçük uzman modülden yalnızca ilgili birkaçı uyanır; enerji
   boyutla değil o anki etkinlikle orantılı.

### Telefonda nasıl çalışırdı?
- Çekirdek 4-bit'te ~150 MB, RAM'de; hafıza depolamada GB'larca.
- Bir cevap = birkaç hafıza okuması + çekirdeğin birkaç turu. Bugünkünden çok daha az RAM ve enerji.
- Zamanla kullanıcıyı tanıyan, ona göre büyüyen kişisel bir model.

## Zor kısımlar (neden henüz yapılmadı)
- **Öğrenme kuralı:** Beyin yerel kurallarla öğreniyor; yapay ağlar backpropagation kullanıyor. Yerel
  kurallar büyük ölçekte henüz onun kadar iyi çalışmıyor. En büyük açık problem
  (bkz. [05_beyinde_yerel_ogrenme.md](05_beyinde_yerel_ogrenme.md)).
- **Donanım piyangosu:** GPU'lar ve telefon işlemcileri yoğun matris çarpımı için tasarlandı;
  seyrek, döngülü, olay güdümlü hesap bunlarda verimsiz. Nöromorfik çipler var ama niş.
- **Boş başlangıç:** İlk gün bir çocuk gibi az şey bilir. Pratik çözüm: hafızayı başlangıçta büyük
  bir LLM'den doldurmak ("okula göndermek").
- **Yanlış öğrenme:** Sürekli öğrenen model yanlışı da öğrenir; neyin doğrulanacağı ve unutulacağı
  ayrı bir tasarım sorunu.

## Bugün denenebilecek parça
Mevcut modelin yanına kalıcı bir **hafıza**: sohbetlerden önemli bilgiler yerel bir veritabanına
yazılır, gerektiğinde bulunup bağlama eklenir. Eğitim gerektirmez; "uyku" ile pekiştirme kısmı
olmaz. Ayrıntı için [06_uygulamaya_aday_fikirler.md](06_uygulamaya_aday_fikirler.md).

## İlgili araştırma yönleri
JEPA (temsil uzayında tahmin), Large Concept Models (cümle düzeyinde kavramlarla çalışma), MoE,
memory layers ve DeepSeek Engram (arama tabloları), test anında öğrenme (örn. Titans), tahminsel
kodlama ağları, nöromorfik donanım, BabyLM yarışması (100 milyon kelimeyle dil öğrenme).
