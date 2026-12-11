# FinTransfer Frontend

Backend'in işlevlerini kullanmak için React + TypeScript + Vite ile yazılmış web arayüzü. İki rol için iki ayrı arayüz vardır; hangisinin açılacağını giriş yapan kullanıcının rolü belirler.

| Rol | Sekmeler |
|---|---|
| Hesap yöneticisi | **Müşteriler** (oluşturma, düzenleme, şifre belirleme), **Hesaplar** (açma, aktif / pasif, bakiye), **Geçmiş** (tüm müşteriler, ters kayıt), **Raporlar** (özet, dönemsel, hesap hareketi, dosya indirme) |
| Müşteri | **Hesaplarım** (yeni hesap açma, bakiye), **İşlemler** (yatır, çek, kendi hesapları arasında veya başka müşteriye transfer), **Geçmiş** (yalnızca kendisinin), **Raporlar** (yalnızca kendi hesap hareketi, dosya indirme) |

Yetkiyi backend uygular; arayüzün sekmeleri gizlemesi yalnızca kullanım kolaylığıdır.

## Çalıştırma

Gereksinimler: **Node.js 18+** ve çalışan backend (`http://localhost:8080`). Backend'i başlatmak için kök README'deki "Hızlı başlangıç" adımına bakın (`docker compose --profile app up --build`).

```
npm install
npm run dev
```

Tarayıcıda: http://localhost:5173

**Giriş:**

- **Hesap yöneticisi** sekmesi: `manager@fintransfer.local` / `Manager123!` (backend'in ilk açılışta oluşturduğu geliştirme yöneticisi; giriş ekranında silik bir ipucu olarak da görünür).
- **Müşteri** sekmesi: önce yönetici olarak bir müşteri oluşturun (şifresiyle birlikte), sonra o e-posta ve şifreyle giriş yapın.
- Giriş ekranındaki **Müşteri / Hesap yöneticisi** sekmesi hesabın rolüyle uyuşmalıdır; uyuşmazsa giriş reddedilir.

**Şifremi unuttum:** Giriş ekranındaki bağlantıyla e-posta girilir. E-posta gönderimi olmadığı için sıfırlama bağlantısı **backend loguna** yazılır (Docker ile çalışıyorsa `docker compose logs backend`, `PASSWORD RESET LINK` satırı). Bağlantı açılınca yeni şifre belirlenir; telefonu kayıtlı müşteriler telefonlarının son 4 hanesini de girer.

İstekler `/api` yoluyla Vite üzerinden backend'e iletilir (CORS ayarı gerekmez). Backend başka bir adresteyse `.env.local` dosyasına `VITE_API_TARGET=http://host:port` yazın.

## Sayfalar (URL'ler)

| Yol | Sayfa | Kim |
|---|---|---|
| `/login` | Giriş (Müşteri / Hesap yöneticisi sekmeleri) | giriş yapmamış |
| `/forgot-password` | Şifre sıfırlama isteği | giriş yapmamış |
| `/reset-password?token=...` | Yeni şifre belirleme | giriş yapmamış |
| `/customers` | Müşteriler | yönetici |
| `/accounts` | Hesaplar | yönetici |
| `/my-accounts` | Hesaplarım | müşteri |
| `/operations` | Yatır / çek / transfer | müşteri |
| `/history` | İşlem geçmişi | yönetici ve müşteri |
| `/reports` | Raporlar ve dosya indirme | yönetici ve müşteri |

Giriş yapmamış kullanıcı hangi adrese giderse gitsin giriş ekranına yönlendirilir; giriş yapmış kullanıcı rolüne uygun ana sayfaya yönlendirilir.

## Özellikler

- **Dosya indirme:** Raporlar ekranında *Raporları getir*'den sonra beliren *Raporu indir* düğmesi, ekranda görünen raporu **CSV** veya **XLSX** olarak indirir (filtreler dahil). Yönetici genel özet ve dönemsel raporu, hesap seçildiyse hesap hareketlerini de alır.
- **Bakiye gizleme:** Bakiyeler varsayılan olarak `*****` görünür. Müşteri her hesapta *Bakiyeyi göster / gizle* ve toplamda *Tümünü göster / gizle* düğmesini kullanır; yönetici *Bakiye sorgula* dediğinde kendi şifresini girer (doğrulama için mevcut giriş ucu kullanılır).
- **Başka müşteriye transfer:** Alıcı hesap numarasıyla doğrulanır; yalnızca kısaltılmış ad görünür (örnek: "Ayşe Y.").
- **Tekrar güvenliği:** Her para hareketi için otomatik `Idempotency-Key` gönderilir; çift tıklama veya ağ hatası sonrası aynı istek tekrarlanırsa backend parayı ikinci kez hareket ettirmez.
- **Uygulama içi pencereler:** Şifre ve metin girişleri tarayıcının `prompt` penceresi yerine uygulamanın kendi pencerelerinde (`PasswordDialog`, `InputDialog`) yapılır.

## Notlar

- Oturum token'ı `sessionStorage` içinde tutulur (sekme kapanınca biter). Token süresi dolarsa giriş ekranına dönülür.
- Bakiye gizleme bir görünüm özelliğidir, güvenlik sınırı değildir; erişim kontrolü backend'dedir.
- Giriş ekranındaki demo yönetici ipucu yalnızca geliştirme içindir; gerçek kullanımda kaldırılmalı ve yönetici bilgileri değiştirilmelidir.
- Dosyalardaki tarihler UTC'dir.
- Derleme kontrolü: `npm run build` (TypeScript denetimi + üretim paketi). Üretim paketini yerelde denemek için `npm run preview`.

## Dizin yapısı

```
fintransfer-frontend/
├── index.html
├── vite.config.ts        geliştirme sunucusu ve /api proxy
└── src/
    ├── main.tsx          giriş noktası
    ├── App.tsx           yönlendirme, rol bazlı menü
    ├── auth.tsx          oturum (token, rol), giriş / çıkış
    ├── api.ts            backend istemcisi (hata ve dosya indirme dahil)
    ├── types.ts, util.tsx
    ├── PasswordDialog.tsx, InputDialog.tsx
    ├── styles.css
    └── pages/            Login, ForgotPassword, ResetPassword, Customers, Accounts,
                          MyAccounts, Operations, History, Reports
```
