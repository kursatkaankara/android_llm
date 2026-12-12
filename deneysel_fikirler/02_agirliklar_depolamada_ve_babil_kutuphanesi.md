# Ağırlıkları depolamada tutmak ve "Babil Kütüphanesi" yaklaşımı

İki soru:
1. Hesaplamada kullanılan ağırlıklar RAM'e yüklenmek yerine doğrudan depolamada (flash) tutulamaz mı?
2. Borges'in Babil Kütüphanesi gibi, cümleleri hesaplamak yerine "doğru konumu bulmak" mümkün değil mi?

**Kısa cevap:** Bizim kullandığımız türden "yoğun" (dense) bir modelde ikisi de işe yaramıyor, çünkü
her token için ağırlıkların neredeyse tamamı okunuyor. Ama iki fikir de güncel araştırmaların
merkezinde ve yeni mimarilerde (MoE, Gemma 3n, DeepSeek Engram) kısmen hayata geçiyor.

## 1. Ağırlıkları RAM yerine depolamada tutmak

İşlemci depolamadaki veri üzerinde doğrudan hesap yapamaz; veri her durumda
depolama → RAM → işlemci yolunu izler. Asıl soru, ağırlıkların RAM'de bekletilmesi mi yoksa her
seferinde depolamadan yeniden okunması mı.

Qwen2.5-1.5B Q4_K_M her token için yaklaşık **935 MiB** ağırlık okur (katmanlar 752 MiB + çıkış
tablosu 183 MiB, ölçüldü). Yalnızca okuma süresinden çıkan **teorik üst sınırlar**:

| Ağırlıklar nerede | Okuma hızı | En iyi ihtimalle |
|---|---|---|
| RAM (LPDDR5) | ~30–50 GB/sn | ~30–50 token/sn |
| UFS 4.0 depolama (yeni amiral gemileri) | ~4 GB/sn | ~4 token/sn (~2 Türkçe kelime/sn) |
| UFS 3.1 depolama (orta segment) | ~2 GB/sn | ~2 token/sn (~1 kelime/sn) |
| eMMC depolama (ucuz telefonlar) | ~0,3 GB/sn | ~0,3 token/sn |

Gerçek hızlar daha düşüktür. Yani depolamadan çalışmak mümkün ama 10 kattan fazla yavaşlatır.

### Zaten çalışan bir istisna: giriş kelime tablosu
Giriş kelime tablosundan (125 MiB) her token için yalnızca **tek bir satır** okunur. Ölçümde bu
kısım RAM'e kopyalanmadı, dosyadan eşlenmiş (`CPU_Mapped`) olarak kaldı; diğer ağırlıklar ise hız
için RAM'de yeniden düzenlendi (repack). Yani fikir, modelin "hesaplama" değil "arama" yapan
kısmında zaten işliyor.

### Depolamadan çalışmanın işe yaradığı durumlar
Her token için ağırlıkların yalnızca küçük bir kısmı gerektiğinde:

- **MoE (uzmanlar karışımı):** Model birçok uzmana bölünür, her token için yalnızca birkaçı çalışır.
- **Seyrek nöronlar:** Apple'ın "LLM in a Flash" (2023) çalışması ve PowerInfer-2 (2024), hangi
  nöronların çalışacağını önceden tahmin edip yalnızca onları depolamadan okuyor. PowerInfer-2,
  47 milyar parametreli TurboSparse-Mixtral-47B modelini OnePlus 12'de (24 GB RAM) 19 GB RAM
  kullanarak saniyede 11,68 token ile çalıştırdı; 7 GB RAM ile hız 2,13 token/sn'ye düştü.
  RAM yine belirleyici.
- **Gemma 3n (Google):** Fikir doğrudan mimaride. E2B modelinin ham parametre sayısı ~5 milyar, ama
  yalnızca ~2 milyarının hızlı bellekte olması gerekiyor. Gerisi katman başına kelime tabloları
  (Per-Layer Embeddings, PLE), yani arama tabloları, ve hızlı depolamada önbelleklenebiliyor.
- **llama.cpp altyapısı:** Uygulamanın kullandığı llama.cpp sürümünde (`b13209`)
  `src/llama-model-loader.h` içinde `TENSOR_READ_LAZY` bayrağı var. Açıklaması: "keep PLE / engrams
  embd tensors on disk, read them on demand". Satırlar önceden getirilebiliyor (`llama_prefetch_rows`).

## 2. Babil Kütüphanesi yaklaşımı

Borges'in kütüphanesinin püf noktası: **her şeyi içerdiği için hiçbir bilgi içermez; bilgi, kitabın
adresindedir.** Anlamlı bir kitabın adresi kitabın kendisi kadar uzundur.

Sayılarla: 151.936 parçalık kelime tablosuyla 20 parçalık tek bir cümlenin ~10^104 olası dizilimi
var (151936^20). Evrendeki atom sayısı ~10^80. 4096 parçalık bir sohbet bağlamı için sayı hayal
edilemez.

Yani "doğru konumu bulmak" işin kolay kısmı değil, işin ta kendisi. LLM'in ağırlıkları, bu
kütüphanede hangi rafların anlamlı olduğunu gösteren sıkıştırılmış bir harita gibi düşünülebilir;
cevap üretmek bu haritayı okumaktır.

### Transformer'ın çekirdeği zaten bir arama sistemi
- **Dikkat (attention)** bir sorgu–anahtar–değer aramasıdır: her yeni kelime, önceki kelimelerden
  hangilerinin kendisiyle ilgili olduğunu arar.
- **İleri beslemeli (feed-forward) katmanların** da anahtar–değer belleği gibi çalıştığı ve bilginin
  büyük kısmının burada saklandığı gösterildi.

Fark: model **yumuşak arama** yapar. Tek bir rafı seçmek yerine bütün rafları ağırlıklı olarak
harmanlar; bu yüzden her seferinde tüm ağırlıkları okumak zorunda kalır. Ama hiç görmediği bir
cümleye cevap verebilmesini sağlayan da bu harmanlama. Saf bir arama tablosu yalnızca içine
konanı geri verebilir.

### Araştırmaların yönü: arama + hesaplama karışımı
Ezber gerektiren şeyler (bilgiler, kalıp ifadeler) ucuz arama tablolarına; düşünme ve birleştirme
küçük bir hesaplama çekirdeğine.

- **DeepSeek Engram (Ocak 2026):** Sık geçen kelime gruplarının (N-gram) karşılığını hesaplamak
  yerine hash ile sabit sürede bir tablodan çekiyor. Yazarlara göre 100 milyar parametrelik bir
  tabloyu GPU yerine ana bellekte tutmanın hız maliyeti %3'ün altında.
- **Bilgi arama (RAG):** Bilgi modelin içinde değil, depolamadaki bir veritabanında durur; model
  ilgili parçayı bulup okur. Telefonda bugün en uygulanabilir olanı: küçük model + büyük yerel
  bilgi bankası.
- **Uygulamadaki küçük örnek:** Önceki mesajlar için hesaplanan ara sonuçlar (KV önbelleği)
  saklanıyor, her turda yeniden hesaplanmıyor.

## Kaynaklar
- [DeepSeek Engram: Conditional Memory via Scalable Lookup (arXiv 2601.07372)](https://arxiv.org/html/2601.07372v1)
- [PowerInfer-2: Fast Large Language Model Inference on a Smartphone (arXiv 2406.06282)](https://arxiv.org/html/2406.06282v3)
- [Introducing Gemma 3n: The developer guide (Google)](https://developers.googleblog.com/en/introducing-gemma-3n-developer-guide/)
