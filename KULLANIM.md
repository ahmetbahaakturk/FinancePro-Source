# Finansım Pro nasıl çalışır?

[Kullanım koşulları](TERMS.tr.md) · [Finansal riskler ve sorumluluk](DISCLAIMER.tr.md) · [KVKK aydınlatma şablonu](KVKK.tr.md)

**İki sürüm de ilk açılışta telefonda çalışır.** Hesap açman, sunucu kurman veya yapılandırma dosyası düzenlemen gerekmez. Depoda kaynak kodu bulunur. Android Studio’da yapay zekâ seçeneği için **personalDebug**, yalnızca elle kayıt için **publicDebug** seç. Eski kişisel kurulumu korumak için yeni kişisel sürüm ayrı yüklenir. Eski sunucudan otomatik aktarım yapılmaz.

İlk deneme için **Diğer → Örnek veriler** bölümünü aç. Bu bölümde yaptığın değişiklikler çıkınca silinir. Kendi bütçene dönünce yedekleme seçeneklerini görebilirsin.

## İlk işlemini kaydet

1. **Ekle** bölümünden gider veya gelir seç. Örneğin hayalî bir kafe için 150 TL gider gir.
2. Tarihi, para birimini ve kategoriyi kontrol et. İstersen açıklama veya belge ekle. Kaydettiğin kaydı **İşlemler** bölümünden açıp düzeltebilirsin.
3. Ana sayfada aynı para birimini seç. Grafikte bir güne veya kategoriye dokunarak o gruptaki işlemleri gör.

**Bildirimden elle eklemek için** uygulamadaki **Banka uygulamaları** listesinden yalnızca gereken uygulamaları seç ve Android’de bildirim erişimine izin ver. **Bildirimler** bölümündeki öneriyi aç. Tutarı, para birimini ve tarihi kontrol edip kaydet. Android’in verdiği erişim seçtiğin uygulamalardan daha geniştir. Özellikle genel sürümde mesajlaşma uygulamalarını seçersen özel yazışmaların da inceleme kutusuna girebilir.

## Telefonda tut veya Google Drive’a yedekle

- **Sadece telefon** için işlem yapmana gerek yok. Uygulamayı veya verilerini silersen tek kopyanı kaybedebilirsin.
- **Google Drive** için telefonda Drive’a giriş yap. **Diğer → Depolama ve yedek → Yedek oluştur** seçeneğine dokun. Android dosya seçicisinin konum menüsünden Drive’ı, doğru hesabı ve özel bir klasörü seçip **FinancePro.fbp** dosyasını kaydet. Cihazdaki bir klasörü seçersen dosya oraya yazılır. Drive listede yoksa veya kalıcı dosya izni vermezse yerel bütçeni kullanmaya devam edebilirsin.
- **Dosya şifresizdir.** Gelir, gider, borç, plan, kayıtlı isim, not, ayar, eşleştirme kayıtları ve ekleri içerir. Dosyayı paylaşma. Yapay zekâ anahtarı, bekleyen mesajlar, bildirim kutusu ve Android izinleri yedeğe girmez.
- Uygulama değişiklikleri aynı dosyaya otomatik yazar. Android arka plan işlemlerini geciktirebilir. **Şimdi yedekle** ile dosyayı kontrol edebilirsin. **Dosya doğrulandı** ifadesi, dosyanın yeniden okunabildiğini gösterir. Telefonu sıfırlamadan önce buluta yüklemenin tamamlandığını Drive’dan ayrıca kontrol et. Kopyayı iki cihazdan aynı anda düzenleme. Yarım kalan yazmalara karşı ayrı bir kopya tut.
- **Yedeklemeyi durdur ve dosyayı koru** bağlantıyı keser. **Dosyadan geri yükle** seçeneğinde değişikliği onaylayıp güvendiğin dosyayı seç. Mevcut bütçenin ve eklerin yerini yedek alır. Kişisel sürümde takip kapanır ve bekleyen otomatik mesajlar temizlenir. Yeniden otomatik yedekleme için yeni dosya oluştur. Dosya sınırı eklerle 512 MiB, dizin sınırı 16 MiB.

## İstersen tek anahtarla yapay zekâyı aç

1. Kişisel sürümde **Diğer → Yapay zekâ bağlantısı** bölümünde OpenAI, Anthropic veya OpenRouter seç. İlk modeli kullanabilir veya değiştirebilirsin. Yalnızca seçtiğin sağlayıcının kendi hesabına ait API anahtarını gir.
2. **Test et ve kullan** doğrudan sağlayıcıya hayalî bir ödeme gönderir. Test ve tekrarlar ücretli olabilir. Başarılı olursa anahtar cihazda şifreli saklanır. Sağlayıcı hesabında harcama sınırı koy. **Ödeme denemesi** ise ayrı bir örnek bütçede tamamen yerel çalışır.
3. **Diğer → SMS ve bildirim izinleri** bölümünde yalnızca istediğin kaynakları aç. Banka bildirimleri için uygulamaları seç. **SMS seçeneği tüm gönderenlerden yeni mesajları, tutar içermeseler bile işleyebilir.** Maskeleme kişisel bilgileri ve kodları kaçırabilir. Bu riski istemiyorsan SMS’i kapalı tut.
4. Etkin kaynaklardan süzülen metin, zaman, kanal, iş yeri eşleştirmeleri ve yakın otomatik hareketler seçtiğin sağlayıcıya gider. OpenRouter başka bir model sağlayıcısına iletebilir. Otomatik kayıtları banka hareketlerinle doğrula.

## Takibi durdurmak ve verileri silmek

Kaynakları kapat ve Android izinlerini kaldır. Anahtarı değiştirmek veya silmek takibi durdurur ve bekleyen otomatik mesajları temizler. Gönderilmiş istekler geri alınamaz. Gerekirse anahtarı sağlayıcı hesabından da iptal et. Uygulamayı silmek Drive’daki kopyaları silmez. Dosya, eski sürümler, çöp kutusu ve sağlayıcı hesabındaki kayıtları ayrıca yönet.

## Destek isterken

Gerçek SMS, banka ekranı, dekont, hesap bilgisi, sunucu adresi, API anahtarı veya `.env` dosyası paylaşma. Sorunu hayalî bilgilerle anlat. [Güvenlik rehberi](SECURITY.md) · [Veri akışı ve KVKK](PRIVACY.md)
