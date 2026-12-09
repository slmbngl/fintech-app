# FinTransfer Backend

Finansal işlem ve para transferi backend sistemi: müşteri ve hesap yönetimi, para yatırma / çekme / transfer,
işlem geçmişi ve raporlama. Odak noktası **veri bütünlüğü ve eşzamanlılık**: bakiye hiçbir koşulda tutarsız
veya negatif olmaz, aynı transfer isteği iki kez para taşımaz, finansal kayıtlar silinmez.

## Kullanılan teknolojiler

| Katman | Teknoloji |
|---|---|
| Dil / Framework | Java 21, Spring Boot 3.5 |
| Veritabanı | PostgreSQL 16 (`NUMERIC(19,2)`) |
| ORM | Spring Data JPA / Hibernate (`ddl-auto: validate`) |
| Şema yönetimi | Flyway (`src/main/resources/db/migration`) |
| API | REST, Bean Validation, global exception handler |
| Dokümantasyon | springdoc-openapi (Swagger UI) |
| Test | JUnit 5, Mockito, Spring Boot Test, Testcontainers |
| Çalıştırma | Docker, Docker Compose |

## Gereksinimler

- JDK 21
- Maven 3.9+
- Docker (PostgreSQL için ve Testcontainers ile entegrasyon testleri için)

## Kurulum ve çalıştırma

```bash
# 1) PostgreSQL'i başlat
docker compose up -d postgres

# 2) Backend'i çalıştır (Flyway şemayı otomatik oluşturur)
mvn spring-boot:run
```

Alternatif: backend'i de Docker ile çalıştırmak için

```bash
docker compose --profile app up --build
```

Swagger UI: **http://localhost:8080/swagger-ui/index.html**  
OpenAPI JSON: http://localhost:8080/v3/api-docs  
Sağlık kontrolü: http://localhost:8080/actuator/health

### PostgreSQL bağlantı ayarları

Varsayılanlar `application.yml` içindedir ve ortam değişkenleriyle değiştirilebilir:

| Ortam değişkeni | Varsayılan |
|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/fintransfer` |
| `DB_USERNAME` | `fintransfer` |
| `DB_PASSWORD` | `fintransfer` |

`docker-compose.yml` aynı bilgilerle `fintransfer` veritabanını oluşturur.

## Testler

```bash
mvn test       # unit testler (Mockito, veritabanı gerektirmez)
mvn verify     # unit + entegrasyon testleri (gerçek PostgreSQL, Testcontainers - Docker gerekir)
```

Entegrasyon testleri (`*IT.java`) H2 değil, **gerçek PostgreSQL** üzerinde çalışır; çünkü satır kilitleri,
constraint'ler, trigger'lar ve `date_trunc` üretimdeki gibi davranmalıdır.

Docker kullanmadan, kendi PostgreSQL'inize karşı çalıştırmak için:

```bash
export TEST_DB_URL=jdbc:postgresql://localhost:5432/fintransfer
export TEST_DB_USERNAME=fintransfer     # varsayılan
export TEST_DB_PASSWORD=fintransfer     # varsayılan
mvn verify
```

Testler boş veritabanı varsaymaz; her test kendi müşteri ve hesaplarını oluşturur.

Testlerin kapsadığı senaryolar:

| Dosya | Senaryolar |
|---|---|
| `CustomerAccountIT` | müşteri oluşturma/güncelleme/listeleme, tekrarlı e-posta, bir müşteriye birden fazla hesap, benzersiz hesap numarası, aktif/pasif |
| `TransactionFlowIT` | para yatırma, başarılı çekme, yetersiz bakiye, başarılı transfer, yetersiz bakiyeyle transfer, pasif hesaba transfer, aynı hesaba transfer, geçersiz tutar, reversal, silme/değiştirme engeli |
| `IdempotencyIT` | mükerrer istek, aynı anahtar farklı içerik (409), anahtarsız transfer, başarısız isteğin tekrarı |
| `ConcurrencyIT` | eşzamanlı çekme, eşzamanlı transfer, çift yönlü transferlerde deadlock olmaması, karışık işlemler, eşzamanlı aynı idempotency anahtarı |
| `TransactionRollbackIT` | transfer ortasında veritabanı hatası → borç ve ledger kaydı geri alınır |
| `TransactionHistoryIT` | tarih / tür / durum / tutar filtreleri, sayfalama, sıralama, müşteri bazlı geçmiş |
| `ReportIT` | özet, günlük / haftalık / aylık rapor, hesap bazlı hareket raporu |
| `ApiIT` | HTTP seviyesinde tüm akış, hata kodları, Swagger UI ve OpenAPI erişilebilirliği |
| `unit/*Test` | servis ve executor iş kuralları (Mockito), kilitleme sırası |

## Kimlik doğrulama ve yetkilendirme

İki rol vardır: **MANAGER** (hesap yöneticisi) ve **CUSTOMER** (müşteri). `POST /api/auth/login` e-posta ve şifre ile
JWT token döner; token her istekte `Authorization: Bearer <token>` başlığıyla gönderilir. Token 60 dakika geçerlidir.

**İlk yönetici:** Uygulama açılışında hiç yönetici yoksa bir tane oluşturulur. Varsayılan bilgiler geliştirme içindir:
`manager@fintransfer.local` / `Manager123!` (`MANAGER_EMAIL` ve `MANAGER_PASSWORD` ortam değişkenleriyle değiştirilir).
Token imzalama anahtarı `JWT_SECRET` ile verilir (en az 32 karakter); varsayılanı yalnızca yerel geliştirme içindir.

**Müşteri girişi:** Yönetici müşteriyi oluştururken bir şifre belirler (`POST /api/customers` gövdesindeki `password`).
Giriş e-postası müşterinin e-postasıdır; e-posta güncellenirse giriş e-postası da birlikte güncellenir.
Girişi olmayan eski bir müşteri için veya şifre sıfırlamak için `PUT /api/customers/{id}/password` kullanılır.

| İşlem | Yönetici | Müşteri |
|---|---|---|
| Müşteri oluşturma, güncelleme, listeleme, şifre belirleme | evet | hayır |
| Hesap açma, hesabı aktif/pasif yapma | evet | hayır |
| Müşteri / hesap detayı, bakiye, hesapların listesi | herkesinki | yalnızca kendisininki |
| İşlem geçmişi (hesap ve müşteri bazlı), işlem detayı | herkesinki | yalnızca kendisininki |
| Para yatırma, çekme, transfer | hayır | yalnızca kendi hesabından |
| Ters kayıt (iptal) | evet | hayır |
| Genel özet ve dönemsel raporlar | evet | hayır |
| Hesap hareket raporu | herkesinki | yalnızca kendi hesabı |
| Alıcı hesap sorgulama (`GET /api/accounts/lookup/{hesapNo}`) | evet | evet |

Tasarım kararları:

- **Yetki kontrolü sunucudadır.** Frontend'in menüleri gizlemesi güvenlik sayılmaz; her endpoint kuralı kendi üzerindeki
  `@PreAuthorize` ile uygulanır. Sahiplik kontrolü `AccessGuard` sınıfındadır.
- **Başkasının verisi 403 döner.** Olmayan bir kimlik de müşteri için 403 döner, böylece başka bir hesabın var olup olmadığı
  sızmaz. Yöneticiler için olmayan kayıt 404'tür.
- **Yönetici para hareketi yapmaz.** Yatırma, çekme ve transfer yalnızca müşterinin kendi hesabından yapılabilir. Yönetici
  görüntüler, yönetir ve ters kayıt oluşturabilir.
- **Transferde alıcı bakiyesi gizlenir.** Müşteri, başka bir müşteriye gönderdiği transferin yanıtında yalnızca kendi
  bakiyesini görür; alıcı da gelen transferde göndericinin bakiyesini görmez. Alıcıyı doğrulamak için hesap numarasıyla
  yalnızca kimlik, hesap numarası, kısaltılmış ad ("Ayşe Y.") ve durum döner.
- **Şifreler BCrypt ile hashlenir.** Giriş hatası, e-posta mı şifre mi yanlış olduğunu belli etmez.
- **Oturum yoktur** (stateless JWT): CSRF ve çerez gerekmez.

## Örnek API istekleri

Aşağıdaki isteklerde `$MGR` yönetici, `$CUS` müşteri token'ıdır. Her isteğe `-H "Authorization: Bearer $TOKEN"` eklenir
(kısalık için bazı örneklerde yazılmamıştır). Swagger'da sağ üstteki **Authorize** düğmesine token yapıştırılır.

```bash
# Giriş (token'ı al)
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"manager@fintransfer.local","password":"Manager123!"}'

# [yönetici] Müşteri oluştur (şifre ile birlikte)
curl -X POST localhost:8080/api/customers -H 'Content-Type: application/json' -H "Authorization: Bearer $MGR" \
  -d '{"firstName":"Ayşe","lastName":"Yılmaz","email":"ayse@example.com","phone":"+905551112233","password":"Sifre1234"}'

# Aynı müşteriye iki hesap aç
curl -X POST localhost:8080/api/customers/1/accounts
curl -X POST localhost:8080/api/customers/1/accounts

# Para yatır
curl -X POST localhost:8080/api/transactions/deposit -H 'Content-Type: application/json' \
  -d '{"accountId":1,"amount":500.00,"description":"Maaş"}'

# Para çek
curl -X POST localhost:8080/api/transactions/withdraw -H 'Content-Type: application/json' \
  -d '{"accountId":1,"amount":100.00}'

# Transfer (Idempotency-Key zorunlu; aynı istek aynı anahtarla tekrar gönderilirse para bir kez taşınır)
curl -X POST localhost:8080/api/transactions/transfer -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 6f1c2b1e-8a4d-4c43-9d57-2c6a9a1f0a11' \
  -d '{"sourceAccountId":1,"targetAccountId":2,"amount":150.00}'

# Bakiye
curl localhost:8080/api/accounts/1/balance

# İşlem geçmişi: filtre + sayfalama + sıralama
curl 'localhost:8080/api/accounts/1/transactions?type=DEPOSIT&from=2026-01-01&to=2026-12-31&minAmount=10&sort=amount,desc&page=0&size=10'

# Müşteri bazlı geçmiş
curl 'localhost:8080/api/customers/1/transactions?status=FAILED'

# Hatalı işlemi ters kayıtla düzelt
curl -X POST localhost:8080/api/transactions/3/reverse -H 'Content-Type: application/json' \
  -d '{"description":"Yanlış hesaba gönderildi"}'

# Hesabı pasife al
curl -X PATCH localhost:8080/api/accounts/2/status -H 'Content-Type: application/json' -d '{"status":"INACTIVE"}'

# Raporlar
curl 'localhost:8080/api/reports/summary?from=2026-01-01&to=2026-12-31'
curl 'localhost:8080/api/reports/periodic?period=DAILY'      # DAILY | WEEKLY | MONTHLY
curl 'localhost:8080/api/reports/accounts/1'
```

### Endpoint özeti

| Grup | Endpoint |
|---|---|
| Auth | `POST /api/auth/login`, `GET /api/auth/me` |
| Customers | `POST /api/customers`, `PUT /api/customers/{id}`, `PUT /api/customers/{id}/password`, `GET /api/customers`, `GET /api/customers/{id}`, `GET\|POST /api/customers/{id}/accounts`, `GET /api/customers/{id}/transactions` |
| Accounts | `GET /api/accounts/lookup/{accountNumber}`, `GET /api/accounts/{id}`, `GET /api/accounts/{id}/balance`, `PATCH /api/accounts/{id}/status`, `GET /api/accounts/{id}/transactions` |
| Transactions | `POST /api/transactions/deposit\|withdraw\|transfer`, `POST /api/transactions/{id}/reverse`, `GET /api/transactions/{id}`, `GET /api/transactions/reference/{ref}` |
| Reports | `GET /api/reports/summary`, `GET /api/reports/periodic`, `GET /api/reports/accounts/{id}` |

### HTTP durum kodları

| Durum | Anlamı |
|---|---|
| 201 | İşlem / kayıt oluşturuldu |
| 200 | Aynı `Idempotency-Key` ile tekrarlanan istek: ilk sonuç döner, `Idempotent-Replayed: true` başlığı eklenir, para taşınmaz |
| 400 | Doğrulama hatası, geçersiz tutar, aynı hesaba transfer, eksik `Idempotency-Key` |
| 401 | Token yok / geçersiz / süresi dolmuş, ya da e-posta veya şifre hatalı |
| 403 | Rolün bu işleme yetkisi yok ya da kayıt başka bir müşteriye ait |
| 404 | Müşteri / hesap / işlem bulunamadı |
| 409 | E-posta zaten kayıtlı, idempotency anahtarı farklı içerikle kullanıldı, işlem zaten reverse edildi |
| 422 | Yetersiz bakiye, pasif hesap (işlem `FAILED` olarak kaydedilir) |
| 503 | Hesap kilidi zamanında alınamadı (`Retry-After: 1`) |

Tüm hatalar aynı gövdeyi döner: `timestamp, status, code, message, path, fieldErrors`.

## Mimari ve teknik tercihler

### Katmanlar

```
controller  →  service  →  repository  →  PostgreSQL
   │              │
   dto            entity / mapper / enums / exception
```

- **controller**: yalnızca HTTP (doğrulama, status kodu, Swagger açıklaması). İş mantığı yoktur.
- **service**: iş kuralları ve transaction sınırları.
- **repository**: Spring Data arayüzleri; filtreler `Specification`, raporlar düz SQL (`ReportRepository`).
- **entity** API'ye asla dönmez; request ve response DTO'ları ayrıdır (`record`).

### Para hareketi nasıl çalışır

Deposit, withdraw, transfer ve reversal aynı işlemin varyasyonlarıdır: *kaynak hesaptan (varsa) düş, hedef
hesaba (varsa) ekle*. Hepsi `TransactionExecutor.execute` içinde **tek bir veritabanı transaction'ında** çalışır:

1. İlgili hesaplar **id sırasına göre** `PESSIMISTIC_WRITE` ile kilitlenir. A→B ve B→A transferleri aynı
   anda gelse de ikisi de önce küçük id'yi kilitler; sıraya girerler, **deadlock oluşmaz**.
2. Idempotency anahtarı kilit altında tekrar kontrol edilir.
3. İş kuralları güncel (kilitli) durum üzerinde kontrol edilir: hesaplar aktif mi, bakiye yeterli mi.
4. Ledger kaydı `PENDING` olarak yazılır, bakiyeler değişir, kayıt `SUCCESS` olur. Herhangi bir hata
   → tüm transaction **rollback**.

### Neden `TransactionService` ve `TransactionExecutor` ayrı?

`TransactionService` bilerek `@Transactional` değildir. Bir iş kuralı işlemi reddettiğinde `Executor`
transaction'ı geri alınır; **ondan sonra** reddedilen deneme `FailedTransactionRecorder` ile yeni bir
transaction'da `FAILED` kayıt olarak yazılır. Tek transaction'da yapılsaydı ya `FAILED` kaydı rollback ile
kaybolurdu ya da bakiye değişiklikleri commit edilmek zorunda kalırdı. Bir `FAILED` kaydı hiçbir zaman bakiye
değişikliği taşımaz.

Hangi hatalar `FAILED` olarak kaydedilir? Mevcut hesaplar üzerindeki reddedilen işlemler (yetersiz bakiye,
pasif hesap). Hiç işlem sayılmayanlar (geçersiz tutar, aynı hesaba transfer, bulunamayan hesap) kaydedilmez.

### Idempotency

- `Idempotency-Key` başlığı transferde **zorunlu**, diğer işlemlerde isteğe bağlıdır.
- Anahtar veritabanında `UNIQUE`'tir. Aynı anahtar + aynı içerik → ilk sonuç döner (200, para taşınmaz).
  Aynı anahtar + farklı içerik (tutar, hesaplar, tür) → 409.
- Eşzamanlı iki istek aynı anahtarla gelirse biri kilit bekler, sonra ilk sonucu görür; unique index son
  güvence olarak ikinciyi engeller.
- Başarısız (`FAILED`) bir isteğin aynı anahtarla tekrarı kayıtlı başarısızlığı döner. Düzeltilmiş bir
  istek için yeni anahtar kullanılmalıdır.

### Ters kayıt (reversal)

Finansal kayıtlar silinmez ve `SUCCESS` olduktan sonra değiştirilmez (veritabanı trigger'ı ile zorunlu).
Hata düzeltmek için `POST /api/transactions/{id}/reverse` para akışını tersine çeviren yeni bir `REVERSAL`
kaydı ekler. Yalnızca `SUCCESS` olan, kendisi reversal olmayan ve daha önce reverse edilmemiş işlemler geri
alınabilir. Reversal da diğer işlemler gibi başarısız olabilir (ör. para artık hesapta değilse); başarısız
bir reversal denemesi sonraki denemeyi engellemez.

### Veritabanı güvenceleri (`V1__init_schema.sql`)

| Güvence | Mekanizma |
|---|---|
| Para tipi | `NUMERIC(19,2)` ↔ `BigDecimal` |
| Negatif bakiye olamaz | `CHECK (balance >= 0)` |
| Tutar > 0 | `CHECK (amount > 0)` |
| Kaynak ≠ hedef | `CHECK (source_account_id <> target_account_id)` |
| İşlem türü ile hesap uyumu | `CHECK` (deposit'te kaynak yok, withdraw'da hedef yok, ...) |
| Benzersiz referans / idempotency anahtarı / hesap no | `UNIQUE` |
| Bir işlem en fazla bir kez reverse edilir | kısmi `UNIQUE` index (`FAILED` olanlar hariç) |
| Kayıtlar silinemez / sonuçlanmış kayıt değişmez | `BEFORE UPDATE OR DELETE` trigger |
| Hesap numarası çakışmaz | `SEQUENCE` |
| Sorgu performansı | `(source_account_id, created_at)`, `(target_account_id, created_at)`, `created_at` index'leri |

Uygulama bir kuralı atlasa bile veritabanı geçersiz veriyi reddeder.

### Raporlama tanımları

Tutarlar yalnızca `SUCCESS` işlemleri sayar. **Giriş** = sisteme dışarıdan para girişi (kaynak hesabı olmayan
işlemler), **çıkış** = sistemden para çıkışı (hedef hesabı olmayan işlemler), **transfer hacmi** = iki hesap
arası hareket. Günlük / haftalık (Pazartesi başlangıçlı) / aylık gruplama PostgreSQL `date_trunc` ile UTC'de
yapılır. Filtre ve rapor tarihleri UTC ve uçlar dahildir.

### Bilinçli olarak yapılmayanlar

- Şifre değiştirme (müşterinin kendi şifresini değiştirmesi), token yenileme ve hesap kilitleme yoktur; şifreyi yönetici sıfırlar.
- Çoklu para birimi yoktur (tüm tutarlar tek para biriminde).
