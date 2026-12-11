# FinTransfer: Finansal İşlem ve Para Transferi Sistemi

Müşteri ve hesap yönetimi, para yatırma / çekme / transfer, işlem geçmişi, raporlama ve CSV / XLSX dışa aktarma sunan bir REST API (backend) ve bu API'yi kullanan bir web arayüzü (frontend). Giriş yapan kullanıcının rolüne göre iki ayrı arayüz açılır: **hesap yöneticisi** ve **müşteri**.

Projenin ağırlığı backend'dedir: para hareketlerinin **tutarlı, eşzamanlılığa dayanıklı ve izlenebilir** olması hedeflenmiştir.

## Proje yapısı

```
fintransfer/
├── fintransfer-backend/    Java 21, Spring Boot, PostgreSQL, Flyway, Docker
└── fintransfer-frontend/   React, TypeScript, Vite
```

Her klasörün kendi README dosyası vardır (ayrıntılı kurulum, test ve tasarım bilgisi için).

## Hızlı başlangıç

Gereksinimler: **Docker** ve **Node.js 18+**. Backend Docker içinde çalıştığı için Java ve Maven kurmanız gerekmez.

**1. Veritabanı ve backend (tek komut)**

```
cd fintransfer-backend
docker compose --profile app up --build
```

İlk çalıştırma birkaç dakika sürer (Maven bağımlılıkları indirilir). Logda `Started FintransferApplication` satırını gördüğünüzde backend `http://localhost:8080` adresinde hazırdır. Durdurmak için `Ctrl+C`; yeniden başlatmak için `docker compose --profile app up`.

**2. Frontend (yeni bir terminalde)**

```
cd fintransfer-frontend
npm install
npm run dev
```

Arayüz `http://localhost:5173` adresinde açılır. İstekler Vite üzerinden `/api` yoluyla backend'e iletilir (CORS ayarı gerekmez).

**3. Giriş**

- **Hesap yöneticisi sekmesi:** `manager@fintransfer.local` / `Manager123!` (backend ilk açılışta bu yöneticiyi kendisi oluşturur; geliştirme içindir).
- **Müşteri sekmesi:** önce yönetici olarak *Müşteriler* ekranından bir müşteri oluşturun (şifresiyle birlikte), sonra o e-posta ve şifreyle müşteri sekmesinden giriş yapın.
- Para yatırma, çekme ve transfer yalnızca **müşteri** hesabından yapılır; yönetici görüntüler, yönetir, rapor alır ve ters kayıt oluşturur.
- *Şifremi unuttum*: e-posta gönderimi olmadığı için sıfırlama bağlantısı backend loglarına yazılır (`docker compose logs backend` içinde `PASSWORD RESET LINK` satırı).

Sorun yaşarsanız (port çakışması vb.): [backend README, "Sık karşılaşılan sorunlar"](fintransfer-backend/README.md#sık-karşılaşılan-sorunlar).

## Teknolojiler

**Backend:** Java 21, Spring Boot 3.5, Spring Security (JWT), Spring Data JPA / Hibernate, PostgreSQL 16 (`NUMERIC` para tipi), Flyway, Bean Validation, springdoc-openapi (Swagger), Apache POI (XLSX), JUnit 5, Mockito, Testcontainers, Docker ve Docker Compose.

**Frontend:** React 18, TypeScript, Vite, React Router.

## Özellikler

- **Roller:** Hesap yöneticisi ve müşteri; yetki kontrolü sunucudadır (`@PreAuthorize`). Müşteri yalnızca kendi verisini görür.
- **Müşteri:** oluşturma, güncelleme, listeleme (e-posta benzersiz), giriş şifresi belirleme.
- **Hesap:** bir müşterinin birden fazla hesabı olabilir; hesap numarası benzersiz ve otomatik üretilir; aktif / pasif durumu vardır. Pasif hesapta finansal işlem yapılamaz. Müşteri kendi adına yeni hesap açabilir.
- **İşlemler:** para yatırma, çekme, hesaplar arası ve başka müşteriye transfer. Her işlemin benzersiz referansı (`TXN-...`) ve durumu (`PENDING`, `SUCCESS`, `FAILED`) vardır. Başarısız işlemler de kayıt altına alınır.
- **İşlem geçmişi:** hesap veya müşteri bazlı; tarih, tür, durum ve tutar filtreleri; sıralama; sayfalama; detay sorgulama.
- **İptal (ters kayıt):** İşlemler silinmez. İptal, para akışı ters çevrilmiş yeni bir `REVERSAL` kaydıdır; orijinal kayıt değişmez.
- **Raporlar:** toplam giriş / çıkış, transfer hacmi, günlük / haftalık / aylık özet, hesap hareket raporu, başarılı / başarısız işlem sayıları.
- **Dışa aktarma:** Raporlar ekranındaki *Raporu indir* düğmesi, ekranda görünen raporu CSV veya XLSX olarak indirir. Yönetici tüm müşterilerin verisini, müşteri yalnızca kendi hesaplarını indirebilir.
- **Şifre sıfırlama:** tek kullanımlık, süreli bağlantı; müşteriler için telefonun son 4 hanesiyle ikinci doğrulama.
- **Bakiye gizleme:** Bakiyeler arayüzde varsayılan olarak `*****` görünür; müşteri göster / gizle düğmesiyle, yönetici kendi şifresini girerek görür (görünüm özelliğidir, güvenlik sınırı değildir; yetki kontrolü backend'dedir).

## İş kuralları

- Tutar sıfırdan büyük olmalı (en fazla 2 ondalık basamak).
- Yetersiz bakiye varsa çekim ve transfer reddedilir; bakiye hiçbir zaman negatif olamaz.
- Pasif hesapla işlem yapılamaz.
- Aynı hesaba transfer yapılamaz.
- Her işlemin referansı benzersizdir.
- Para hareketi yalnızca müşterinin kendi hesabından yapılır; yönetici para hareketi yapmaz.

## Teknik tercihler

- **Katmanlı mimari:** controller, service, repository, entity, dto, mapper, exception, security, config. Entity'ler API'ye açılmaz, DTO kullanılır. Hatalar tek bir global exception handler'da standart bir JSON gövdesiyle döner.
- **Para tipi:** Kodda `BigDecimal`, veritabanında `NUMERIC(19,2)`. Kayan noktalı sayı kullanılmaz.
- **Atomik transfer:** Bir transfer tek bir veritabanı transaction'ında yapılır; ortada hata olursa borçlandırma dahil her şey geri alınır.
- **Eşzamanlılık:** Hesap satırları pessimistic lock ile kilitlenir. Transferde iki hesap her zaman artan id sırasıyla kilitlenir, böylece zıt yönlü iki transfer birbirini kilitleyemez (deadlock). Ek güvenlik için hesapta `@Version` vardır.
- **Idempotency:** İstekler `Idempotency-Key` başlığıyla tekrar güvenli hale gelir. Aynı anahtar ve aynı içerikle gelen istek parayı ikinci kez hareket ettirmez, ilk sonucu döndürür (`200` ve `Idempotent-Replayed: true`). Aynı anahtar farklı içerikle gelirse `409` döner. Transferde bu başlık zorunludur.
- **Veritabanı güvenceleri:** Bakiye ≥ 0, tutar > 0, kaynak ≠ hedef gibi kurallar `CHECK` kısıtlarıyla veritabanında da uygulanır. Bir tetikleyici, finansal kayıtların silinmesini ve tamamlandıktan sonra değiştirilmesini engeller.
- **Şema yönetimi:** Flyway ile sürümlü migration (V1–V5). Hibernate otomatik şema üretimi kapalıdır (`ddl-auto: validate`).
- **Başarısız işlemlerin kaydı:** Ana transaction geri alındığında bile `FAILED` kaydı ayrı bir transaction'da (`REQUIRES_NEW`) yazılır.
- **Raporlar:** Toplamlar veritabanında SQL ile hesaplanır (tüm veriyi belleğe çekmez). Tarihler UTC'dir.
- **Güvenlik:** Stateless JWT, BCrypt ile hashlenmiş şifreler, başkasının verisi için `403` (kimliğin var olup olmadığı sızmaz), şifre sıfırlama token'ının yalnızca hash'i saklanır.

Ayrıntılar: [fintransfer-backend/README.md](fintransfer-backend/README.md).

## Swagger

Tüm endpoint'ler Swagger üzerinden denenebilir (sağ üstteki **Authorize** düğmesine giriş yanıtındaki token yapıştırılır):

http://localhost:8080/swagger-ui/index.html

## Testler

```
cd fintransfer-backend
docker compose up -d postgres     # veritabanı çalışmıyorsa
mvn verify                        # unit + entegrasyon testleri
```

Ortam değişkeni ayarlamak gerekmez: entegrasyon testleri Docker Compose'taki PostgreSQL'e bağlanır ve kendi `fintransfer_test` veritabanını otomatik oluşturur (geliştirme verisine dokunmaz). `mvn test` yalnızca unit testleri çalıştırır ve veritabanı gerektirmez. Entegrasyon testleri H2 yerine gerçek PostgreSQL üzerinde çalışır; satır kilitleri, kısıtlar ve tetikleyiciler üretimdeki gibi davranmalıdır.

Kapsam: iş kuralları, atomiklik ve rollback, eşzamanlı transferler (bakiye ve toplam para korunumu, deadlock olmaması), idempotency, işlem geçmişi filtreleri, raporlar, kimlik doğrulama ve yetkilendirme, şifre sıfırlama, CSV / XLSX dışa aktarma ve HTTP katmanı.

## API özeti

Tüm endpoint'ler (giriş ve şifre sıfırlama hariç) `Authorization: Bearer <token>` başlığı ister.

| Metot | Yol | Açıklama | Kim |
|---|---|---|---|
| POST | `/api/auth/login` | Giriş, token döner | herkes |
| POST | `/api/auth/forgot-password` | Şifre sıfırlama bağlantısı iste | herkes |
| POST | `/api/auth/reset-password/check` | Bağlantı geçerli mi, telefon sorulacak mı | herkes |
| POST | `/api/auth/reset-password` | Bağlantıyla yeni şifre belirle | herkes |
| GET | `/api/auth/me` | Oturumdaki kullanıcı | giriş yapmış |
| POST | `/api/customers` | Müşteri oluştur (şifresiyle) | yönetici |
| GET | `/api/customers` | Müşterileri listele (sayfalı) | yönetici |
| GET / PUT | `/api/customers/{id}` | Müşteri getir / güncelle | yönetici; getir: müşteri kendisi |
| PUT | `/api/customers/{id}/password` | Giriş şifresi belirle / sıfırla | yönetici |
| POST / GET | `/api/customers/{id}/accounts` | Hesap aç / müşterinin hesapları | yönetici veya müşteri kendisi |
| GET | `/api/customers/{id}/transactions` | Müşteri işlem geçmişi | yönetici veya müşteri kendisi |
| GET | `/api/accounts/lookup/{accountNumber}` | Alıcı hesabı doğrula | giriş yapmış |
| GET | `/api/accounts/{id}` | Hesap detayı | yönetici veya hesap sahibi |
| GET | `/api/accounts/{id}/balance` | Bakiye sorgula | yönetici veya hesap sahibi |
| PATCH | `/api/accounts/{id}/status` | Hesabı aktif / pasif yap | yönetici |
| GET | `/api/accounts/{id}/transactions` | Hesap işlem geçmişi | yönetici veya hesap sahibi |
| POST | `/api/transactions/deposit` | Para yatır | müşteri (kendi hesabı) |
| POST | `/api/transactions/withdraw` | Para çek | müşteri (kendi hesabı) |
| POST | `/api/transactions/transfer` | Transfer (`Idempotency-Key` zorunlu) | müşteri (kendi hesabından) |
| POST | `/api/transactions/{id}/reverse` | Ters kayıtla iptal | yönetici |
| GET | `/api/transactions/{id}` | İşlem detayı | yönetici veya işlemin tarafı |
| GET | `/api/transactions/reference/{reference}` | Referansla işlem sorgula | yönetici veya işlemin tarafı |
| GET | `/api/reports/summary` | Genel özet | yönetici |
| GET | `/api/reports/periodic` | Günlük / haftalık / aylık rapor | yönetici |
| GET | `/api/reports/accounts/{id}` | Hesap hareket raporu | yönetici veya hesap sahibi |
| GET | `/api/export/all` | Tüm müşteri, hesap ve işlemler (XLSX / CSV) | yönetici |
| GET | `/api/export/customers/{id}` | Bir müşterinin hesap ve işlemleri | yönetici veya müşteri kendisi |
| GET | `/api/export/report` | Raporlar ekranının dosyası (XLSX / CSV) | yönetici; müşteri: kendi `accountId`'si |

Geçmiş uç noktalarında `from`, `to`, `type`, `status`, `minAmount`, `maxAmount`, `page`, `size`, `sort` parametreleri kullanılabilir. Tarihler UTC'dir ve uçlar dahildir.

Örnek istekler (curl) ve ayrıntılar backend README'sindedir: [Örnek API istekleri](fintransfer-backend/README.md#örnek-api-istekleri).

## Hata yanıtları

Tüm hatalar aynı biçimde döner:

```json
{
  "timestamp": "2026-12-09T17:00:00Z",
  "status": 422,
  "code": "INSUFFICIENT_BALANCE",
  "message": "Insufficient balance on account 1: available 10.00, requested 50.00",
  "path": "/api/transactions/withdraw",
  "fieldErrors": []
}
```

| HTTP | Durum |
|---|---|
| 400 | Doğrulama hatası, geçersiz tutar, aynı hesaba transfer, eksik `Idempotency-Key`, geçersiz parametre |
| 401 | Token yok / geçersiz / süresi dolmuş, e-posta veya şifre hatalı |
| 403 | Rolün bu işleme yetkisi yok ya da kayıt başka bir müşteriye ait |
| 404 | Müşteri, hesap veya işlem bulunamadı (yönetici için) |
| 409 | E-posta zaten kayıtlı, idempotency anahtarı çakışması, işlem zaten iptal edilmiş |
| 422 | Yetersiz bakiye, hesap pasif |
| 503 | Kayıt başka bir işlem tarafından meşgul (`Retry-After: 1`) |

## Teslim edilenler

| Beklenen | Nerede |
|---|---|
| Çalışan backend | `fintransfer-backend`, `docker compose --profile app up --build` |
| Veritabanı şeması ve migration dosyaları | `fintransfer-backend/src/main/resources/db/migration` (V1–V5) |
| API endpoint dokümantasyonu | Swagger UI, bu README ve backend README'si |
| Unit ve entegrasyon testleri | `fintransfer-backend/src/test` |
| Dockerfile ve Docker Compose | `fintransfer-backend/Dockerfile`, `fintransfer-backend/docker-compose.yml` |
| Kurulum ve çalıştırma adımları | bu README (Hızlı başlangıç) ve klasör README'leri |
| Mimari ve teknik tercihler | backend README'si, "Mimari ve teknik tercihler" |

## Bilinen sınırlar

Bilinçli olarak yapılmayanlar: giriş yapmış müşterinin kendi şifresini değiştirmesi (şifre yalnızca "şifremi unuttum" akışıyla veya yönetici tarafından sıfırlanır), token yenileme, hesap kilitleme, "şifremi unuttum" için hız sınırı, gerçek e-posta gönderimi (bağlantı backend loguna yazılır), çoklu para birimi. Giriş ekranındaki demo yönetici bilgisi yalnızca gösterim içindir. Ayrıntılar backend README'sindedir.
