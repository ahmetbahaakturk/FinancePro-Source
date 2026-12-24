# FinancePro kullanım koşulları

24 Aralık 2026 · [English](TERMS.md) · [Kullanım rehberi](KULLANIM.md) · [Riskler ve sorumluluk](DISCLAIMER.tr.md)

## 1. Kapsam

Bu depo, tek kişilik bütçe takibi için Android kaynak kodunu ve isteğe bağlı sunucu bileşenlerini sunar. Depo üzerinden çalışan bir bütçe hizmeti, kullanıcı hesabı, yedekleme alanı, yapay zekâ kredisi veya kesintisiz destek taahhüdü verilmez. Kaynak kodu yayımlamak, projeyi yayımlayan kişiye kurduğunuz sistemdeki verilere kendiliğinden erişim sağlamaz.

Bu sürümde projenin tamamını kapsayan bir yazılım lisansı bulunmuyor. Deponun herkese açık olması tek başına sınırsız yeniden dağıtım veya ticari kullanım izni vermez. Bu koşullar ek hak tanımaz. Kanundan ve [GitHub koşullarından](https://docs.github.com/en/site-policy/github-terms/github-terms-of-service) doğan haklar, GitHub’da görüntüleme ve çatallama dahil, saklıdır. [Tabler lisansı](app/src/main/assets/licenses/TABLER-LICENSE.txt) gibi üçüncü taraf lisansları kendi bileşenlerine uygulanır. Bu belgeler, bir işletmecinin kullanıcılarıyla ayrıca yapacağı sözleşmenin veya sunması gereken aydınlatmanın yerine geçmez.

## 2. Sürüm ve sunucu seçimi

- **Genel sürüm** bütçeyi cihazda tutar. Bildirim incelemesini açarsanız seçtiğiniz uygulamaların önizlemelerini saklayabilir. Bir önerinin kayda dönüşmesini siz onaylarsınız. Cihazdaki verileri silerseniz sunucudan geri yükleyemezsiniz.
- **Kişisel sürüm** derleme sırasında belirlenen kimlik doğrulama ve ödeme sunucularını kullanır. Giriş yaptığınızda bütçe eşitlemesi başlar. Notlar, kişiler, borçlar ve ekler de yedeğe girebilir. Bu işlem yapay zekâ bağlantısından ve mesaj takibinden bağımsızdır.
- Başkasının derlediği bir APK’ya giriş yapmadan önce sunucuları kimin işlettiğini ve hangi verileri alacağını doğrulayın. Sunucu veya hesap değiştirirken önce bekleyen işleri ve son yedeği kontrol edin. Farklı bir hesap ya da sunucu için ayrı kurulum kullanın.

## 3. İzinler, mesajlar ve başkalarının verileri

Yalnızca kullanmaya yetkili olduğunuz cihazları, hesapları, belgeleri ve anahtarları kullanın. Başka bir kişiyi habersiz izlemek, hesap bilgilerini toplamak veya yetkisiz veri aktarmak için uygulamayı kullanmayın.

Kişisel sürümde SMS ve banka bildirimi takibi ayrı ayrı açılır. **SMS takibi her göndericiden gelen yeni mesajları kapsayabilir.** Banka uygulaması seçimi SMS’i sınırlamaz. Tanınmayan güvenlik kodları ve özel yazışmalar filtreyi geçebilir. Bu riski kabul etmiyorsanız SMS’i kapalı tutun. Android izni, başka kişilerin verilerini işleme veya aktarma yetkisini tek başına sağlamaz.

## 4. Sağlayıcılar ve ücretler

Sunucu, Google ile giriş ve model sağlayıcısı için kullandığınız hizmetlerin koşullarını, veri işleme uygulamalarını ve ücretlerini kontrol edin. Sunucunuz sağlayıcı anahtarını kullanabilir ve verileri işlerken okuyabilir. **Test et ve kullan** gerçek bir model isteği gönderir. Bağlantı testi, otomatik işlemler ve yeniden denemeler ücret doğurabilir. Bütçeyi ve harcama limitlerini ilgili sağlayıcı hesabından yönetin.

## 5. Kendi sunucunuzu işletiyorsanız

Bu bölüm veri işleme risklerini açıklar. Başkalarına hizmet sunma veya yazılımı dağıtma izni vermez.

1. **Rolleri belirleyin.** İşleme amaçlarını ve yöntemlerini kimin belirlediğini, hangi tarafın kimin adına işlem yaptığını fiilî düzene göre değerlendirin. Sunucu sahibi, kod yazarı ve hizmet sağlayıcı farklı roller üstlenebilir. Bu metin kimseyi kanundan doğan sorumluluklarından kurtarmaz.
2. **Veri akışını belgeleyin.** Her amaç için gerekli verileri, hukuki sebebi, alıcıları ve saklama süresini belirleyin. Mesaj gönderenler, rehberde kayıtlı kişiler, borç ilişkilerinin tarafları ve belgelerde adı geçen kişiler de etkilenebilir. Özel nitelikli veriler için ayrıca değerlendirme yapın.
3. **Aktarımları kontrol edin.** Barındırma, yedek, kimlik doğrulama ve model hizmetlerinin verileri nerede işlediğini, uzaktan erişimi ve sonraki aktarımları inceleyin. Gerekli hukuki şartları doğrulamadan aktarımı başlatmayın.
4. **Kişileri bilgilendirin.** Gerekli olduğunda [KVKK şablonunu](KVKK.tr.md) gerçek kuruluma uyarlayın. Başvuru kanalı sağlayın. İşleme açık rızaya dayanıyorsa rızayı aydınlatmadan ayrı alın. Android izin ekranını veya bu depoyu tek başına yeterli saymayın.
5. **Erişimi ve saklamayı yönetin.** Yetkileri sınırlayın, trafik ve kayıtları koruyun, güvenlik güncellemelerini uygulayın. Sunucuda işlenmemiş mesajlar için otomatik süre sınırı yoktur. Bekleyen işler, sonuçlar, yedekler ve günlükler için fiilen uygulanabilen silme süreçleri oluşturun.
6. **Olaylara hazırlanın.** Erişim ihlalini durdurun, etkilenen verileri belirleyin, gerekli kayıtları koruyun ve uygulanabilir bildirim yükümlülüklerini zamanında değerlendirin. Anahtarları veya gerçek mesajları herkese açık hata kayıtlarına koymayın.

## 6. Kullanımı sonlandırma

Takip seçeneklerini kapatın, gerekli Android izinlerini kaldırın ve sunucu kuyruğunu kontrol edin. Önceden kabul edilmiş işler sonradan tamamlanabilir. Çıkış yapmak veya uygulamayı silmek sunucudaki verileri ya da sağlayıcı hesabını silmez. Gerekiyorsa sağlayıcı anahtarını iptal edin ve işletmeciyle saklanan kopyaları değerlendirin. [Saklama ve silme ayrıntıları](PRIVACY.md#retention-and-deletion) · [Güvenlik rehberi](SECURITY.md)

## 7. Geçerli hükümler

Kullandığınız sürümle birlikte gelen lisans bildirimlerini ve [sorumluluk açıklamasını](DISCLAIMER.tr.md) saklayın. Belgelerdeki güncellemeler önceki sürümlerde geçerli şekilde verilmiş hakları geriye dönük olarak ortadan kaldırmaz. Emredici hükümler ve vazgeçilemeyen haklar saklıdır.
