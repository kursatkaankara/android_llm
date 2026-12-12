# Yerel LLM (Local LLM) — Android

Android telefonda **tamamen çevrimdışı** çalışan bir LLM sohbet uygulaması. Çıkarım
[llama.cpp](https://github.com/ggml-org/llama.cpp) ile doğrudan cihazın işlemcisinde yapılır;
uygulamanın **internet izni yoktur**, sohbetler telefondan çıkmaz.

*English summary below.*

## İndirme

APK'lar GitHub Actions ile derlenir ve **[Releases](../../releases)** sayfasında yayınlanır:

| Dosya | Açıklama |
|---|---|
| `LocalLLM-<sürüm>.apk` | Yalnızca uygulama (küçük). Kendi GGUF modelinizi içe aktarırsınız. |
| `LocalLLM-<sürüm>-with-model.apk` | Uygulama + gömülü **Qwen2.5-1.5B-Instruct (Q4_K_M)** modeli (~1,1 GB). Kurar kurmaz, internetsiz çalışır. |

Gereksinimler: Android 9+, 64-bit ARM (arm64-v8a) işlemci. 1,5 milyar parametreli model için ~3 GB boş RAM önerilir.

## Özellikler

- Akışlı (token token) yanıt, durdurma, yeniden üretme, kopyalama
- Sohbet geçmişi (cihazda JSON olarak saklanır), çoklu sohbet
- Modelin kendi sohbet şablonunu kullanır (Qwen, Llama 3, Gemma, Phi, Mistral, … ; bilinmeyenlerde ChatML)
- Önceki mesajlar KV önbellekte tutulur; her turda yalnızca yeni metin işlenir
- Bağlam dolunca en eski mesajlar otomatik olarak çıkarılır
- `<think>` bloklarını (akıl yürüten modeller) katlanabilir olarak gösterir
- Ayarlar: sistem istemi, sıcaklık, top-p/top-k/min-p, tekrar cezası, yanıt uzunluğu, bağlam boyutu, iş parçacığı sayısı
- Cihazın CPU özelliklerine göre (ARMv8.0 … ARMv9.2, dotprod, i8mm, SVE, SME) en hızlı llama.cpp çekirdeği çalışma anında seçilir
- Türkçe ve İngilizce arayüz

## Model ekleme

Uygulama GGUF biçimindeki sohbet (instruct) modelleriyle çalışır. Bir `.gguf` dosyasını bir kez
(bilgisayarda ya da telefon tarayıcısında) indirin, ardından **Modeller → GGUF modeli içe aktar** ile seçin.
Dosya uygulamanın özel depolama alanına kopyalanır; orijinali silebilirsiniz.

Telefon için önerilen boyutlar (Q4_K_M): Qwen2.5-1.5B/3B-Instruct, Llama-3.2-3B-Instruct, Gemma-3-1B-it, SmolLM2-1.7B-Instruct.

## Derleme

### GitHub Actions

`.github/workflows/android.yml` her push'ta çalışır:

1. llama.cpp'yi (sürüm `app/src/main/cpp/CMakeLists.txt` içinde sabitlenmiştir) NDK ile derler ve APK'yı oluşturur.
2. Hugging Face'ten modeli indirip modelli ikinci APK'yı oluşturur (model dosyası APK içinde sıkıştırılmadan durur ve doğrudan oradan belleğe eşlenir; kopyalanmaz).
3. Her iki APK'yı `v1.0.<çalışma no>` etiketiyle bir GitHub Release olarak yayınlar. `v*` etiketi push'lamak o sürüm adıyla yayınlar.
   Varsayılan dal dışındaki dallardan gelen sürümler "pre-release" olarak işaretlenir.

**Actions → Build APK & Release → Run workflow** ile elle de başlatılabilir (modelli APK ve yayınlama isteğe bağlı).

### İmzalama

Güncellemelerin sorunsuz kurulabilmesi için tüm sürümler aynı anahtarla imzalanır. Depoda varsayılan olarak
**herkese açık** bir anahtar bulunur (`keystore/localllm-public.jks`, parola `localllm-public`). Kendi gizli
anahtarınızı kullanmak için depo ayarlarında şu Actions sırlarını tanımlayın:

| Sır | Değer |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | `base64 -w0 release.jks` çıktısı |
| `SIGNING_STORE_PASSWORD` | keystore parolası |
| `SIGNING_KEY_ALIAS` | anahtar adı |
| `SIGNING_KEY_PASSWORD` | anahtar parolası |

(Anahtar değişirse, eski sürümü kaldırıp yenisini kurmanız gerekir.)

### Yerelde

Android Studio veya komut satırı (JDK 17+, Android SDK, NDK r29, CMake 3.31.6):

```bash
./gradlew assembleRelease
```

llama.cpp derleme sırasında indirilir; internetsiz derleme için `-PllamaCppDir=/yol/llama.cpp` verin.
Modelli APK için: `-PbundledModelDir=klasor` (içinde `models/<ad>.gguf` olmalı).

Yerel çıkarım katmanı (`app/src/main/cpp/llm_engine.*`) masaüstünde de test edilebilir; bkz. `tools/host-test/`.

## Mimari

```
app/src/main/cpp/
  llm_engine.{h,cpp}   llama.cpp üzerinde JNI'den bağımsız C++ katmanı (model, oturum, örnekleme, KV önbellek)
  llm_jni.cpp          Kotlin <-> C++ köprüsü (metinler UTF-8 bayt dizisi olarak taşınır)
  CMakeLists.txt       llama.cpp'yi indirir; her ARM özellik seviyesi için ayrı CPU arka ucu derler
app/src/main/java/.../
  llm/                 LlamaNative (JNI), LlmEngine (tek iş parçacığında tüm native çağrılar)
  data/                ayarlar, model deposu (gömülü + içe aktarılan), sohbet kaydı
  ui/                  Jetpack Compose arayüzü (sohbet, modeller, ayarlar)
```

---

## English

**Local LLM** is an Android chat app that runs large language models **entirely on the phone** using
llama.cpp. It has no internet permission at all.

- Download the APK from **[Releases](../../releases)**: the small APK lets you import any GGUF model;
  the `-with-model` APK ships Qwen2.5-1.5B-Instruct (Q4_K_M, Apache-2.0) and works right after install.
- Requires Android 9+ on 64-bit ARM. The best llama.cpp CPU kernel (ARMv8.0 … ARMv9.2 with dotprod/i8mm/SVE/SME)
  is chosen at runtime.
- Built by GitHub Actions on every push; releases are tagged `v1.0.<run number>` (or the pushed `v*` tag).
- Signing uses a public key by default so updates install over each other; set the `SIGNING_*` secrets
  above to sign with your own private key.

### Third-party licenses

llama.cpp / ggml: MIT. The bundled Qwen2.5-1.5B-Instruct model: Apache-2.0 (Qwen team, Alibaba Cloud).
