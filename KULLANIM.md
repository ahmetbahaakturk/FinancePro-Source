# Finansım Pro nasıl çalışır?

[Kullanım koşulları](TERMS.tr.md) · [Finansal riskler ve sorumluluk](DISCLAIMER.tr.md) · [KVKK aydınlatma şablonu](KVKK.tr.md)

**Kendi sunucunu kuruyorsan** [işletmeci sorumluluklarını](TERMS.tr.md#5-kendi-sunucunuzu-işletiyorsanız) incele. Aydınlatma şablonunu kendi kurulumuna göre ayrı bir kopyada tamamla. Gerçek iletişim bilgilerini ve kullanıcı verilerini bu depoya ekleme.

**Bütçen yalnızca telefonda kalsın istiyorsan genel sürümü seç.** İlk deneme için **Diğer → Örnek veriler** bölümünü aç. Deneme bütçesinde işlem ekleyebilir, bir borç ödeyebilir ve grafiklerin nasıl değiştiğini görebilirsin. Örneklerden çıkınca yaptığın denemeler silinir.

| Özellik | Genel sürüm | Kişisel sürüm |
| --- | --- | --- |
| Bütçeyi açma | Hesap gerekmez | Kendi sunucunda izin verdiğin Google hesabı gerekir |
| Gelir, gider, borç, düzenli plan ve ekler | Telefonda tutulur | Telefonda tutulur ve girişten sonra kendi sunucuna yedeklenir |
| Seçili uygulamaların bildirimleri | Telefonda incelersin, kaydı sen onaylarsın | Otomatik takip kapalıyken telefonda incelersin |
| Yeni SMS ve otomatik bildirim takibi | Yok | İki ayrı seçenek de başlangıçta kapalı |
| Yapay zekâ | Yok | Kendi sunucun üzerinden kendi sağlayıcı hesabın kullanılır |

Bu depo kaynak kodu içerir. Hazır bir sunucu, Google hesabı veya yapay zekâ kredisi sağlamaz. Kişisel sürümün adresleri ve hesap ayarı derleme sırasında belirlenir. **Başkasının derlediği kişisel APK’yı kullanırsan verilerin onun belirlediği sunucuya gidebilir.**

## İlk işlemini kaydet

1. **Ekle** bölümünden gider veya gelir seç. Örneğin hayalî bir kafe için 150 TL gider gir.
2. Tarihi, para birimini ve kategoriyi kontrol et. İstersen açıklama veya belge ekle. Kaydettiğin kaydı **İşlemler** bölümünden açıp düzeltebilirsin.
3. Ana sayfada aynı para birimini seç. Grafikte bir güne veya kategoriye dokunarak o gruptaki işlemleri gör.

**Bildirimden elle eklemek için** uygulamadaki **Banka uygulamaları** listesinden yalnızca gereken uygulamaları seç ve Android’de bildirim erişimine izin ver. **Bildirimler** bölümündeki öneriyi aç. Tutarı, para birimini ve tarihi kontrol edip kaydet. Android’in verdiği erişim seçtiğin uygulamalardan daha geniştir. Özellikle genel sürümde mesajlaşma uygulamalarını seçersen özel yazışmaların da inceleme kutusuna girebilir.

## Kişisel sürümde üç ayrı işlem

### 1. Giriş ve yedekleme

[Kendi sunucunu yapılandırdıktan](README.md#self-hosting-the-personal-edition) sonra **Google ile giriş yap** seçeneğini kullan. “Giriş servisi henüz yapılandırılmadı.” uyarısı alırsan üç derleme ayarını kontrol et ve uygulamayı yeniden derle. Örnek adresler gerçek bir servise bağlanmaz.

**Girişle birlikte eşitleme başlar.** SMS ve bildirim takibi kapalı olsa bile bütçen, açıklamalar, kişi ve kurumlar, ayarlar, işlem eşleştirmeleri ve eklediğin dosyalar sunucuna aktarılabilir. Yapay zekâya gönderilen mesaj paketi bu yedekten ayrıdır.

**Diğer → Bütçe ve VPS → Şimdi kontrol et** ile durumu kontrol et. Telefonu değiştirmeden önce **VPS ile güncel** yazısını ve son kayıt zamanını doğrula. Eşitlenmemiş değişiklikler eski telefonda kalır. Yeni ve boş kurulumda aynı hesapla giriş yaptığında doğrulanmış son yedek geri yüklenebilir.

İki kopya farklıysa **Telefondaki kopyayı kullan** sunucudaki bütçenin, **Sunucudaki kopyayı kullan** telefondaki bütçenin üzerine yazar. Emin değilsen seçimi iptal et. Bu seçenekler iki bütçeyi birleştirmez.

### 2. Bağlantıyı dene

- **Diğer → Ödeme denemesi** ile sunucu bağlantısını dene. İki hayalî bildirim tek bir 150 TL kahve gideri oluşturur. Kayıt ayrı deneme bütçesine yazılır. Bu deneme SMS okumaz ve yapay zekâ çağrısı yapmaz.
- **Diğer → Uygulama ayarları → Yapay zekâ bağlantısı** bölümünden sağlayıcını ve modelini seç. Kendi API anahtarını girip **Test et ve kullan** düğmesine dokun. Sunucun hayalî bir işlemle sağlayıcıya gerçek bir istek gönderir. **Bu deneme ve sonraki model çağrıları ücretli olabilir.** Ekrandaki maliyet tahmini bir harcama sınırı değildir.

### 3. İstersen otomatik takibi aç

**Diğer → SMS ve bildirim izinleri** bölümünde yalnızca kullanmak istediğin kaynağı aç. Android iznini verirsen ilgili takip başlayabilir. Yalnızca seçili banka uygulamalarını izlemek istiyorsan **Banka bildirimleri** seçeneğini aç ve **SMS** seçeneğini kapalı tut.

> [!WARNING]
> SMS takibinde banka gönderenleriyle sınırlı bir liste yoktur. Tutar içermeyen yeni SMS’ler ve özel yazışmalar da işleme girebilir. Geçmiş SMS kutusu taranmaz. Uygulama tanıdığı güvenlik mesajlarını eler, bazı numaraları ve bağlantıları maskeler. Adlar, tutarlar, açıklamalar veya tanınmayan bir doğrulama kodu metinde kalabilir. Bu riski kabul etmiyorsan SMS takibini açma.

Telefon uygun mesajları sıraya alır. İlk gönderim için hedef yaklaşık beş dakikadır. Bağlantı ve Android’in arka plan kısıtlamaları süreyi değiştirebilir. Sunucun seçtiğin sağlayıcıya maskelenmiş metni, zamanı, kaynağın türünü, bilinen işletme adlarını ve yakın zamandaki bazı otomatik işlemleri gönderebilir.

Model, örneğin aynı ödemeye ait bir SMS ve banka bildirimini tek gider olarak eşleştirebilir. Uygulama doğrulamadan geçen sonuçları otomatik kaydeder. **Hatalı veya yinelenen kayıtlar olabilir.** Tutarları banka hareketlerinle karşılaştır. İsim ve kategori eşleşmelerini **Olası isimler** bölümünden incele. Uygulamadaki kayıtlar bankanda ödeme veya para transferi başlatmaz.

## Takibi durdurmak ve verileri silmek

- İlgili takip seçeneğini kapatınca o kaynağa ait telefonda bekleyen gönderimler temizlenir. Manuel bildirim incelemesini de durdurmak istiyorsan Android ayarlarından bildirim erişimini kaldır. SMS iznini ayrıca kaldırabilirsin.
- Sunucunun daha önce kabul ettiği işler sonradan tamamlanabilir. Anahtar eklemeden de sunucuya mesaj yüklenebilir. Yeni bir sağlayıcı etkinleştirdiğinde sıradaki eski mesajlar da bu sağlayıcıya gidebilir.
- **Çıkış yap** veya uygulamayı kaldırmak sunucudaki bütçeyi, anahtarı ve yedekleri silmez. Anahtarın kullanımını durdurmak için sağlayıcı hesabından iptal et. Sunucu verilerinin silinmesi için [saklama ve silme rehberine](PRIVACY.md#retention-and-deletion) bak.
- Genel sürümde sunucudan geri yükleme yoktur. Uygulama verilerini temizlersen veya uygulamayı kaldırırsan yerel bütçeni kaybedebilirsin.

## Destek isterken

Gerçek SMS, banka ekranı, dekont, hesap bilgisi, sunucu adresi, API anahtarı veya `.env` dosyası paylaşma. Sorunu hayalî bilgilerle anlat. [Güvenlik rehberi](SECURITY.md) · [Veri akışı ve KVKK](PRIVACY.md)
