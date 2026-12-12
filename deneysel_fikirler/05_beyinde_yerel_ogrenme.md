# Beyin yerel kurallarla nasıl öğreniyor?

## Sorun: kredi atama problemi

Bir hata yapıldığında 100 trilyon sinapstan hangisi suçlu, hangisi ne kadar değişmeli?

Yapay ağlar bunu **backpropagation** ile çözer: hata sinyali, ileri giderken kullanılan ağırlıkların
aynısı üzerinden geriye gönderilir. Beyin bunu yapamaz:

- Sinapslar tek yönlü çalışır, sinyal geri akmaz.
- Bir nöron, kendisinden sonra gelen nöronların sinaps güçlerini bilemez ("ağırlık taşıma problemi").
- Beyin "önce ileri, sonra geri" diye iki ayrı aşamada çalışmaz; sürekli akar.

**Kısa cevap:** "Yerel" kural, "yalıtılmış" kural demek değil. Her sinaps yalnızca kendi çevresindeki
bilgiyi kullanır, ama o çevreye üç tür sinyal ulaşır:

1. **İki taraftaki nöronların etkinliği** — "birlikte ateşlenen nöronlar birbirine bağlanır" (Hebb).
2. **Bütün beyne yayılan genel sinyaller** — örn. dopamin: "beklediğimden iyi/kötü oldu".
3. **Üst bölgelerden gelen geri bildirim** — "ben şunu bekliyordum".

Bu üçünün birleşimi backpropagation'ın işine kabaca yaklaşabiliyor gibi görünüyor.

## Bilinenler (sağlam deneysel kanıtı olanlar)

1. **Öğrenme fiziksel bir değişim.** Sinapslar güçlenip zayıflayabiliyor (LTP/LTD; ilk kez 1973'te
   tavşan hipokampusunda). Yeni reseptörler ekleniyor, dendritlerde yeni dikencikler büyüyor.
2. **Zamanlama nedenselliği yakalıyor (STDP).** A, B'den birkaç milisaniye önce ateşlenirse bağ
   güçlenir, sonra ateşlenirse zayıflar. Sinaps "A, B'ye neden oldu mu?" sorusunu yerel olarak cevaplıyor.
3. **Dopamin bir tahmin hatası sinyali.** Maymun deneylerinde (1990'lar): ödül beklenenden iyiyse
   dopamin nöronları ateşleniyor, beklendiği gibiyse susuyor, kötüyse etkinlik düşüyor. Pekiştirmeli
   öğrenmedeki "zamansal fark hatası" ile matematiksel olarak aynı.
4. **Sinapslar etiketleniyor (üç faktörlü öğrenme).** Az önce etkin olan sinapslar birkaç saniyeliğine
   işaretli kalıyor; dopamin geç gelse bile yalnızca işaretliler değişiyor. Hem "hangi sinaps" hem
   "ödül geç geldi" sorununu çözüyor.
5. **Denge mekanizmaları.** Hebb kuralı tek başına kararsız (güçlü bağ daha da güçlenir). Nöronlar
   tüm sinapslarını orantılı ölçekleyip etkinliklerini sabit bir aralıkta tutuyor.
6. **Hızlı ve yavaş iki öğrenme sistemi.**
   - Hipokampus tek seferde öğreniyor: farelerde tek denemede, saniyeler süren bir sinyalle yeni bir
     "yer hücresi" oluşabiliyor.
   - Korteks yavaş öğreniyor.
   - Fareler gün içindeki labirent rotalarını uykuda hızlandırılmış olarak tekrar oynatıyor; bu
     tekrarlar bozulunca hafıza zayıflıyor.
7. **Anıların fiziksel izi var.** Farelerde öğrenme sırasında etkin olan hücreler ışıkla yeniden
   uyarılınca hayvan o anıyı hatırlıyormuş gibi davrandı (2012).
8. **Beyin sürekli tahmin yapıyor.** Beklenen bir ses gelmediğinde sesin yokluğuna da tepki veriyor;
   tahmin hatası sinyalleri beynin hemen her yerinde.

## Bilinmeyenler ve tartışmalı konular

1. **Derin katmanlarda kredi nasıl atanıyor?** En büyük açık soru. Adaylar:
   - **Geri besleme hizalaması (2016):** Hatayı geriye rastgele, sabit bağlantılarla göndermek de işe
     yarıyor; ileri ağırlıklar zamanla bunlara uyum sağlıyor. Küçük ağlarda çalışıyor, büyük
     problemlerde zorlanıyor.
   - **Tahminsel kodlama:** Her katman alttakini tahmin ediyor, yalnızca hatalar yukarı iletiliyor.
     Belirli koşullarda backpropagation'a yaklaştığı gösterildi.
   - **Dendritik hata:** Piramidal nöronların alt dendritleri aşağıdan gelen bilgiyi, üst dendritleri
     yukarıdan gelen beklentiyi alıyor; nöron hatayı kendi içinde hesaplayabilir. Tek atışların
     bilgiyi, ani ateşleme patlamalarının "şimdi öğren" mesajını taşıdığı öne sürülüyor.
   - **Forward-Forward (Hinton, 2022):** Geri geçiş yerine biri gerçek biri sahte veriyle iki ileri
     geçiş; uyanıklık/uyku ile bağlantılı olabilir.

   Hiçbirinin beynin yaptığı şey olduğu kanıtlanmadı; hiçbiri büyük ölçekte backpropagation kadar
   iyi çalışmıyor.
2. **Tek bir dopamin sinyali yeterli mi?** 100 trilyon sinapsa tek bir sayı çok az bilgi taşır. 2020'de
   dopamin nöronlarının bir **dağılım** kodladığı bulundu (iyimser ve kötümser tahminler). Fikir önce
   yapay zekâda (DeepMind, dağılımsal pekiştirmeli öğrenme) geliştirilip sonra beyinde bulundu.
3. **Anılar nasıl on yıllarca kalıyor?** Sinaps proteinleri günler içinde yenileniyor, dikencikler gelip
   gidiyor. PKMζ gibi moleküller aday, bulmaca çözülmüş değil.
4. **Uyku tam olarak ne yapıyor?** Tekrar oynatma kesin. Pekiştirme mi, gereksiz bağları budama mı,
   ikisi birden mi tartışmalı. REM ve derin uykunun rolleri net değil.
5. **Ne kadarı doğuştan, ne kadarı öğrenilmiş?** Dil için "doğuştan dil yetisi mi, istatistiksel
   öğrenme mi?" tartışması; LLM'ler bunu yeniden alevlendirdi.
6. **Tek bir nöron ne kadar akıllı?** 2021'de tek bir kortikal nöronun davranışını taklit etmek için
   5–8 katmanlı bir yapay ağ gerektiği gösterildi. Bir biyolojik nöron, kendi başına küçük bir ağ.
7. **Glia hücreleri ne kadar katkı veriyor?** Astrositlerin sinapsları etkilediği biliniyor; öğrenmedeki
   rolleri yeni anlaşılmaya başlıyor.

## Yapay zekâ için anlamı
- Beyin, yerel kurallarla büyük ölçekte öğrenmenin **mümkün olduğunun** kanıtı; tarif henüz tam bilinmiyor.
- Backpropagation, öğrenmek için tüm ara sonuçları saklamayı ve ayrı bir geri geçişi gerektiriyor;
  eğitim bu yüzden çok bellek ve enerji yiyor. Yerel öğrenme, cihaz üzerinde, sürekli ve az bellekle
  öğrenmek demek; [04_alternatif_mimari_cekirdek_hafiza_uyku.md](04_alternatif_mimari_cekirdek_hafiza_uyku.md)
  içindeki "her an öğrenir" parçasının önündeki asıl engel bu.
- Hipokampus gibi tek seferlik kayıt yapan bir hafıza ise bugün bile eğitim gerektirmeden yapılabilir.
