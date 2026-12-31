# Phone PC Bridge

Windows PC ile Android telefon arasında doğrudan yerel ağ köprüsü kuran uzaktan kontrol uygulaması. Harici sunucu veya VPN gerektirmez.

## Özellikler

- **QR ile eşleştirme** için Android uygulamasındaki **QR Tara** düğmesini kullanın. Tek kullanımlık kod 2 dakika geçerlidir. Kodu veya ekran görüntüsünü paylaşmayın.
- **Ağda bul** daha önce eşleştirdiğiniz PC’nin adresi değiştiğinde onu yeniden bulur. Telefon, bulunan PC’nin sertifikasını ve kayıtlı erişim iznini doğrular.
- **Uygulamalar** bölümü ilk kurulumda boş gelir. **+ Uygulama veya link ekle** düğmesiyle Steam oyunları, Masaüstü ve Başlat Menüsü kısayolları aranarak eklenebilir. Ayrıca özel link / protokol kısayolları (`https://music.youtube.com`, `https://open.spotify.com`, `steam://`, `spotify:` vb.) doğrudan telefondan tanımlanabilir; web kısayolları Windows varsayılan tarayıcısında açılır. Sıralamak için bir kısayola basılı tutup başka bir kısayolun üzerine sürükleyin. Aynı yerde bırakırsanız sıra seçebilir veya kısayolu kaldırabilirsiniz. Sıra telefon ve tablet düzenlerinde korunur.
- **Uzak Kontrol:** Kendi eklediğiniz Deck kısayolları, medya kontrolü, ses mikseri, fare & klavye, PC sistem durumu (CPU/RAM/mikrofon), açık pencereler ve OBS WebSocket sahne geçişi.

## Kurulum

**v1.3.1 veya daha eski bir sürümden geçiyorsanız** eski PC uygulamasını sistem tepsisinden tamamen kapatın. [Son sürümden](https://github.com/uurpy/phone-pc-bridge/releases/latest) iki dosyayı da indirin ve yeniden eşleştirin. Eski sürüm arka planda çalışırsa eski bağlantı açık kalır.

1. Windows 10/11 bilgisayarda **phone-pc-bridge.exe** dosyasını çalıştırın. İlk açılışta ağ izni istenirse **Evet** seçin ve Windows PowerShell için yönetici onayı verin.
2. Android 8.0 ve üzeri telefona **phone-pc-bridge.apk** dosyasını kurun. Telefon ve PC aynı yerel ağda olmalı.
3. PC’de **Yeni QR** düğmesine basın. Telefonda uygulamanın içinden **QR Tara** seçeneğini açın ve kamera izni verin. Birden fazla ağ varsa PC’de **Sonraki Ağ IP** ile telefona bağlı ağı seçin.

### Güncelleme ve Windows başlangıcı

1.5.0 sürümünden itibaren uygulama açıldığında ve açıkken yaklaşık altı saatte bir GitHub üzerinden imzalı sürüm bilgisi alınır. Hesap gerekmez. Kontrol ve indirme için internet gerekir. Telefon ile bilgisayar arasındaki komutlar yerel ağda kalır.

- **Android** uygulamayı kullanırken yeni sürümü bildirir. 1.5.0 sürümünde **PC**, 1.6.0 ve sonrasında **Ayarlar** sekmesinden veya eşleştirme ekranından elle de kontrol edebilirsiniz. **Güncelle** seçeneğine dokunun. Android sorarsa PC Bridge için bu kaynaktan yüklemeye izin verin ve sistemin kurulum ekranında onaylayın.
- **Windows** yeni sürümü sistem tepsisinden bildirir. **Güncelle** düğmesi paketi indirir, imzalı sürüm bilgisindeki dosya özetiyle karşılaştırır ve uygulamayı aynı konumdan yeniden başlatır. Önceki sürüm aynı klasörde yedeklenir. Uygulamayı yazma izniniz olan sabit bir klasörde tutun.
- **Windows ile başlat** düğmesi geçerli Windows kullanıcısının oturum açma ayarını değiştirir. Açıkken eşleşmiş bilgisayarda uygulama sistem tepsisinde başlar. Dosyayı taşırsanız ayarı yeni konumdan yeniden açın.

Önceki sürümlerden 1.5.0’a ilk geçişte iki uygulamayı da elle güncelleyin.

### Windows ağ izni

PC sürümü 1.4.1 ile birlikte Bridge açılırken mevcut izinleri kontrol eder. İzin eksikse veya Windows daha önce uygulamayı engellediyse Bridge onayınızı ister. Onay verirseniz yalnızca bu dosyaya, özel ağdaki yerel cihazlar için izin verir. Varsayılan bağlantı TCP 8765, ağda bulma UDP 8766 kullanır. Güvenlik duvarı açık kalır. Onayı reddederseniz uygulamayı yeniden açarak tekrar deneyebilirsiniz.

Dosyanın adı, konumu veya portu değişirse tekrar onay gerekebilir. Güncelleme sırasında eski uygulamayı tepsiden kapatıp aynı dosyanın üzerine kaydedin. Genel ağlar otomatik olarak özel ağa çevrilmez. İş veya okul bilgisayarındaki yönetici kısıtlamaları için ağ yöneticinize danışın.

### Erişim ve güvenlik

- Eski sürümlerde yerel ağdaki komutlar varsayılan olarak kimlik doğrulaması olmadan, açık metinle iletilebiliyordu. v1.4.0 ile kontrol bağlantısı HTTPS kullanır. Telefon PC sertifikasını QR üzerinden doğrular. PC her komutta telefona verdiği erişim anahtarını denetler.
- Windows kimlik dosyasını kullanıcı hesabıyla korur. Telefonda eşleşme bilgileri Android Keystore ile şifrelenir.
- Telefon kaybolursa PC’de **Eşleşmeleri sil** seçeneğini onaylayın. Tüm telefonların erişimi iptal olur. Kullanacağınız cihazları tekrar eşleştirin. Telefondan PC’yi unutmak yalnızca o telefondaki kaydı siler.
- Eşleşen telefon PC’de uygulama açabilir, klavye ve fareyi kontrol edebilir. Yalnızca güvendiğiniz cihazları eşleştirin. Portları internete açmayın. Bilinmeyen kaynaklardan yapılandırma dosyası almayın.

### İsteğe Bağlı `actions.json` Özelleştirmesi

Uygulama varsayılan olarak `%APPDATA%`, `%LOCALAPPDATA%` ve `%USERPROFILE%` ortam değişkenlerini kullanan gömülü bir yapılandırma ile çalışır. İsterseniz `phone-pc-bridge.exe` yanına kendi `actions.json` dosyanızı koyup kısayolları veya **PC Uyandır** (`wake`) için kendi MAC adresinizi tanımlayabilirsiniz.

## Telefon ve tablet

- **PC** işlemci, bellek ve güç kontrollerini gösterir. Boş bellek ve mikrofonlar için **Ayrıntıları göster** seçeneğini kullanın.
- **Ayarlar** sekmesinde bağlantı, eşleştirme, görünüm ve güncelleme seçenekleri bulunur. Yatay Deck’te dişli simgesine dokunun.
- **Kontrol** sekmesinde tek parmakla dokunarak sol tıklayın. İki parmakla dokunarak sağ tıklayın veya iki parmakla sürükleyerek kaydırın. Klasik düğmeler için **Fare düğmelerini göster** seçeneğini açın.
- Uygulama iki yönde de tam ekran çalışır. Sistem çubuklarını geçici olarak göstermek için ekranın kenarından içeri kaydırın.

## Pencereler ve görünüm

Açık uygulamalar listesindeki **Kapat** düğmesi seçilen pencereye Windows’un normal kapatma isteğini gönderir. Uygulama kaydetmeyi sorabilir veya sistem tepsisine küçülebilir.

**Görünüm ayarları** içinden kendi görselinizi seçin. İki ekran yönünde aynı görseli veya her yön için ayrı bir görsel kullanabilirsiniz. Dikey ve yatay seçimler ayrı kaydedilir. İlk ayarda **Dikey – Sığdır** tüm görseli gösterir. **Yatay – Doldur** ekranı kaplamak için kenarlardan kırpar. Önceden kaydedilmiş tercihler korunur. Görsel seçmediğinizde düz koyu zemin kullanılır.

## Kaynaktan Derleme

### PC (Rust)

```powershell
cd server-rust
cargo build --release
```

Çıktı `server-rust\target\release\phone-pc-bridge-rust.exe` olarak oluşur.

### Android

```powershell
cd android
.\gradlew.bat assembleRelease
```

Küçültülmüş APK `app/build/outputs/apk/release/app-release.apk` konumunda oluşur. Güncelleme uyumluluğu için mevcut yerel debug imza anahtarı kullanılır. Farklı anahtarla derlenen APK, kurulu sürümün üzerine yüklenemez.

### Sürüm yayımlama

Her GitHub sürümüne iki paketi ve bu paketler için oluşturulan imzalı dosyayı birlikte ekleyin. Bir platform değişmediyse o platformun önceki sürüm numarasını ve dosyasını kullanın. Windows için Cargo paket sürümünü, Android için versionName ve versionCode değerlerini güncelleyin.

PowerShell 7.4 veya üzeriyle yayıncı hesabında çalıştırın. Özel anahtar Windows hesabıyla korunur ve depoya eklenmez. Mevcut açık anahtarı değiştirmek, önceki kurulumların yeni sürüm bilgilerini doğrulamasını engeller.

```powershell
./tools/sign-release.ps1 -Directory ./release -Tag 1.5.0 -Android 1.5.0 -Windows 1.5.0
```
Klasörde phone-pc-bridge.exe ve phone-pc-bridge.apk bulunmalı. Komut updates.json üretir.
