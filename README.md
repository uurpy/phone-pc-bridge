# Phone PC Bridge

Windows PC ile Android telefon arasında doğrudan yerel ağ köprüsü kuran uzaktan kontrol uygulaması. Harici sunucu veya VPN gerektirmez.

## Özellikler

- **QR Eşleşmesi:** PC uygulamasındaki pencere ve `/pair` sayfası yerel ağ arayüzleri için çevrimdışı QR kodları üretir. Android uygulamasındaki **QR Tara** düğmesi veya telefon kamerası (`phonepcbridge://pair?...`) ile tek taramada eşleşir.
- **Ağda Açık Uygulama Keşfi:** Android uygulamasındaki **Ağda bul** düğmesi UDP `8766` üzerinden aynı ağdaki açık PC Bridge sunucularını bulur; birden fazla PC açıksa seçim listesi sunar.
- **Uygulamalar** bölümü ilk kurulumda boş gelir. **+ Uygulama veya link ekle** düğmesiyle Steam oyunları, Masaüstü ve Başlat Menüsü kısayolları aranarak eklenebilir. Ayrıca özel link / protokol kısayolları (`https://music.youtube.com`, `https://open.spotify.com`, `steam://`, `spotify:` vb.) doğrudan telefondan tanımlanabilir; web kısayolları Windows varsayılan tarayıcısında açılır. Sıralamak için bir kısayola basılı tutup başka bir kısayolun üzerine sürükleyin. Aynı yerde bırakırsanız sıra seçebilir veya kısayolu kaldırabilirsiniz. Sıra telefon ve tablet düzenlerinde korunur.
- **Uzak Kontrol:** Kendi eklediğiniz Deck kısayolları, medya kontrolü, ses mikseri, fare & klavye, PC sistem durumu (CPU/RAM/mikrofon), açık pencereler ve OBS WebSocket sahne geçişi.

## Kurulum

Hazır dosyaları [Releases](../../releases/latest) sayfasından indirin:

1. **PC (Windows 10/11):** `phone-pc-bridge.exe` dosyasını çalıştırın. Windows Güvenlik Duvarı izin isterse yerel ağ (TCP `8765`, UDP `8766`) erişimine izin verin.
2. **Telefon (Android 8.0+):** `phone-pc-bridge.apk` dosyasını kurun, PC penceresindeki QR kodu taratın veya **Ağda bul** düğmesini kullanın.

### İsteğe Bağlı `actions.json` Özelleştirmesi

Uygulama varsayılan olarak `%APPDATA%`, `%LOCALAPPDATA%` ve `%USERPROFILE%` ortam değişkenlerini kullanan gömülü bir yapılandırma ile çalışır. İsterseniz `phone-pc-bridge.exe` yanına kendi `actions.json` dosyanızı koyup kısayolları veya **PC Uyandır** (`wake`) için kendi MAC adresinizi tanımlayabilirsiniz.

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
.\gradlew.bat assembleDebug
```
