# YTBS Bot

ytbs.teias.gov.tr'ye 15 dakikada bir ölçüm girişi yapan kişisel Android (tablet) uygulaması.

- Kotlin, Jetpack Compose, minSdk 29
- YTBS sayfası uygulama içinde (WebView); giriş elle yapılır, oturum uygulamada kalır
- Giriş adımları PC botuyla aynı: dilim kontrolü, kutuları tek tek yaz ve doğrula, "+", tabloda doğrula
- Her push'ta GitHub Actions imzalı APK'yı `build-<numara>` sürümü olarak yayınlar; uygulama oradan güncellenir

## Yol haritası
- [x] 1. YTBS sayfası, elle değer girişi, test modu, güncelleme
- [x] 2. SCADA laptopundan (laptop/ klasöründeki YTBS Ekran programı, aynı Wi-Fi) OCR ile okuma, 15 dk'da bir otomatik giriş, oturum alarmı
- [ ] 3. Bara bağlantısı (girişleri yaz, kademe/yağ oku)
