# FinTransfer Backend

Finansal işlem ve para transferi backend sistemi: müşteri ve hesap yönetimi, para yatırma / çekme / transfer, işlem geçmişi, raporlama ve CSV / XLSX dışa aktarma. Odak noktası veri bütünlüğü ve eşzamanlılık: bakiye hiçbir koşulda tutarsız veya negatif olmaz, aynı transfer isteği iki kez para taşımaz, finansal kayıtlar silinmez.

## Kullanılan teknolojiler

| Katman | Teknoloji |
|---|---|
| Dil / Framework | Java 21, Spring Boot 3.5 |
| Güvenlik | Spring Security, JWT (HS256), BCrypt |
| Veritabanı | PostgreSQL 16 (`NUMERIC(19,2)`) |
| ORM | Spring Data JPA / Hibernate (`ddl-auto: validate`) |
| Şema yönetimi | Flyway (`src/main/resources/db/migration`) |
| API | REST, Bean Validation, global exception handler |
| Dışa aktarma | Apache POI (XLSX), özel CSV yazıcı |
| Dokümantasyon | springdoc-openapi (Swagger UI) |
| Test | JUnit 5, Mockito, Spring Boot Test, Testcontainers |
| Çalıştırma | Docker, Docker Compose |

## Gereksinimler

- **Docker** (PostgreSQL ve isterseniz backend için).
- **JDK 21** ve **Maven 3.9+**: yalnızca backend'i Docker dışında çalıştırmak veya testleri çalıştırmak için.

## Kurulum ve çalıştırma

Bu klasörde (`fintransfer-backend`) çalıştırın.

**Seçenek A: her şey Docker'da (Java / Maven gerekmez)**

```
docker compose --profile app up --build
```

PostgreSQL ve backend birlikte kalkar; Flyway şemayı otomatik oluşturur. Logda `Started FintransferApplication` görününce hazırdır. İlk derleme birkaç dakika sürer.

**Seçenek B: veritabanı Docker'da, backend kendi makinenizde (geliştirme)**

```
docker compose up -d postgres
mvn spring-boot:run
```

**Docker komutları**

| Komut | Ne yapar |
|---|---|
| `docker compose --profile app up --build` | Derler ve PostgreSQL + backend'i başlatır |
| `docker compose --profile app up -d` | Aynısı, arka planda (imaj yeniden derlenmez) |
| `docker compose logs -f backend` | Backend loglarını izler (şifre sıfırlama bağlantısı burada görünür) |
| `docker compose --profile app down` | Konteynerleri durdurur, veri korunur |
| `docker compose --profile app down -v` | Konteynerleri durdurur **ve veritabanı volume'ünü siler** |
| `docker compose up -d postgres` | Yalnızca PostgreSQL |

`--profile app` yazılmazsa yalnızca PostgreSQL başlar. Kodu değiştirdiyseniz `--build` ekleyin.

Swagger UI: http://localhost:8080/swagger-ui/index.html
OpenAPI JSON: http://localhost:8080/v3/api-docs
Sağlık kontrolü: http://localhost:8080/actuator/health

**Docker imajı:** `Dockerfile` iki aşamalıdır. Önce Maven ile derlenir (`-DskipTests`; testler ayrıca `mvn verify` ile çalışır), sonra yalnızca JRE içeren küçük bir imajda, root olmayan `appuser` ile çalıştırılır.

## Yapılandırma

Varsayılanlar `application.yml` içindedir ve ortam değişkenleriyle değiştirilebilir. Docker Compose ile çalışırken değişkenler `docker-compose.yml` içindeki `backend` servisinin `environment` bölümünden geçer.

| Ortam değişkeni | Varsayılan | Açıklama |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://localhost:5432/fintransfer` | Veritabanı adresi |
| `DB_USERNAME` | `fintransfer` | |
| `DB_PASSWORD` | `fintransfer` | |
| `JWT_SECRET` | geliştirme değeri | Token imzalama anahtarı, en az 32 karakter. **Gerçek kullanımda değiştirin.** |
| `MANAGER_EMAIL` | `manager@fintransfer.local` | İlk yöneticinin e-postası |
| `MANAGER_PASSWORD` | `Manager123!` | İlk yöneticinin şifresi. **Gerçek kullanımda değiştirin.** |
| `FRONTEND_URL` | `http://localhost:5173` | Şifre sıfırlama bağlantısının adresi |
| `POSTGRES_PORT` | `5432` | Yalnızca Compose: PostgreSQL'in bilgisayarınızdaki portu |

`docker-compose.yml`, `fintransfer` veritabanını aynı bilgilerle oluşturur.

## Testler

```
docker compose up -d postgres     # veritabanı çalışmıyorsa
mvn test                          # yalnızca unit testler (Mockito; veritabanı gerektirmez)
mvn verify                        # unit + entegrasyon testleri
```

**Ortam değişkeni ayarlamak gerekmez.** Entegrasyon testleri (`*IT.java`) H2 değil, gerçek PostgreSQL üzerinde çalışır; çünkü satır kilitleri, kısıtlar, tetikleyiciler ve `date_trunc` üretimdeki gibi davranmalıdır. Veritabanı şu sırayla seçilir (`TestDatabase` sınıfı):

1. `TEST_DB_URL` ortam değişkeni tanımlıysa o veritabanı kullanılır (isteğe bağlı: `TEST_DB_USERNAME`, `TEST_DB_PASSWORD`; varsayılan `fintransfer` / `fintransfer`).
2. Değilse `docker compose up -d postgres` ile kalkan PostgreSQL kullanılır (`POSTGRES_PORT` değişkeni varsa o port). Testler orada ayrı bir **`fintransfer_test`** veritabanını ilk çalıştırmada kendisi oluşturur; geliştirme verisine (`fintransfer`) dokunulmaz.
3. İkisi de yoksa Testcontainers ile tek kullanımlık bir PostgreSQL konteyneri başlatılır (çalışan bir Docker gerekir).

Testler boş veritabanı varsaymaz; her test kendi müşteri ve hesaplarını oluşturur, bu yüzden aynı veritabanında defalarca çalıştırılabilir.

Testlerin kapsadığı senaryolar:

| Dosya | Senaryolar |
|---|---|
| `CustomerAccountIT` | müşteri oluşturma / güncelleme / listeleme, tekrarlı e-posta, bir müşteriye birden fazla hesap, benzersiz hesap numarası, aktif / pasif |
| `TransactionFlowIT` | para yatırma, başarılı çekme, yetersiz bakiye, başarılı transfer, yetersiz bakiyeyle transfer, pasif hesaba transfer, aynı hesaba transfer, geçersiz tutar, reversal, silme / değiştirme engeli |
| `IdempotencyIT` | mükerrer istek, aynı anahtar farklı içerik (409), anahtarsız transfer, başarısız isteğin tekrarı |
| `ConcurrencyIT` | eşzamanlı çekme, eşzamanlı transfer, çift yönlü transferlerde deadlock olmaması, karışık işlemler, eşzamanlı aynı idempotency anahtarı |
| `TransactionRollbackIT` | transfer ortasında veritabanı hatası: borç ve ledger kaydı geri alınır |
| `TransactionHistoryIT` | tarih / tür / durum / tutar filtreleri, sayfalama, sıralama, müşteri bazlı geçmiş |
| `ReportIT` | özet, günlük / haftalık / aylık rapor, hesap bazlı hareket raporu |
| `SecurityIT` | giriş, sahte / süresi dolmuş token, rol ve sahiplik kuralları, başkasının verisi (403), yöneticinin para hareketi yapamaması, şifrelerin hash'lenmesi |
| `PasswordResetIT` | her e-posta için aynı yanıt, tek kullanımlık ve süreli bağlantı, yalnızca hash saklanması, telefon doğrulaması, 3 yanlış denemede bağlantının yanması |
| `ExportIT` | XLSX / CSV içeriği, formül enjeksiyonu koruması, tarih aralığı, rol ve sahiplik kuralları, parametre doğrulama |
| `ApiIT` | HTTP seviyesinde tüm akış, hata kodları, Swagger UI ve OpenAPI erişilebilirliği, sağlık ucu |
| `unit/*Test` | servis ve executor iş kuralları (Mockito), kilitleme sırası, CSV ve XLSX yazıcıları (`TableCsvTest`, `TableXlsxTest`) |

## Kimlik doğrulama ve yetkilendirme

İki rol vardır: `MANAGER` (hesap yöneticisi) ve `CUSTOMER` (müşteri). `POST /api/auth/login` e-posta ve şifre ile JWT token döner; token her istekte `Authorization: Bearer <token>` başlığıyla gönderilir. Token 60 dakika geçerlidir.

**İlk yönetici:** Uygulama açılışında hiç yönetici yoksa bir tane oluşturulur. Varsayılan bilgiler geliştirme içindir: `manager@fintransfer.local` / `Manager123!` (`MANAGER_EMAIL` ve `MANAGER_PASSWORD` ile değiştirilir).

**Müşteri girişi:** Yönetici müşteriyi oluştururken bir şifre belirler (`POST /api/customers` gövdesindeki `password`, 8–72 karakter). Giriş e-postası müşterinin e-postasıdır; e-posta güncellenirse giriş e-postası da birlikte güncellenir. Girişi olmayan eski bir müşteri için veya şifreyi sıfırlamak için `PUT /api/customers/{id}/password` kullanılır.

| İşlem | Yönetici | Müşteri |
|---|---|---|
| Müşteri oluşturma, güncelleme, listeleme, şifre belirleme | evet | hayır |
| Hesap açma | herhangi bir müşteri için | yalnızca kendisi için |
| Hesabı aktif / pasif yapma | evet | hayır |
| Müşteri / hesap detayı, bakiye, hesapların listesi | herkesinki | yalnızca kendisininki |
| İşlem geçmişi (hesap ve müşteri bazlı), işlem detayı | herkesinki | yalnızca kendisininki |
| Para yatırma, çekme, transfer | hayır | yalnızca kendi hesabından |
| Ters kayıt (iptal) | evet | hayır |
| Genel özet ve dönemsel raporlar | evet | hayır |
| Hesap hareket raporu | herkesinki | yalnızca kendi hesabı |
| Dışa aktarma | tüm veri, tek müşteri, rapor | yalnızca kendi verisi ve kendi hesap raporu |
| Alıcı hesap sorgulama (`GET /api/accounts/lookup/{hesapNo}`) | evet | evet |

**Tasarım kararları:**

- **Yetki kontrolü sunucudadır.** Frontend'in menüleri gizlemesi güvenlik sayılmaz; her endpoint kuralı kendi üzerindeki `@PreAuthorize` ile uygulanır. Sahiplik kontrolü `AccessGuard` sınıfındadır.
- **Başkasının verisi `403` döner.** Olmayan bir kimlik de müşteri için `403` döner, böylece başka bir hesabın var olup olmadığı sızmaz. Yöneticiler için olmayan kayıt `404`'tür.
- **Yönetici para hareketi yapmaz.** Yatırma, çekme ve transfer yalnızca müşterinin kendi hesabından yapılabilir. Yönetici görüntüler, yönetir ve ters kayıt oluşturabilir.
- **Transferde alıcı bakiyesi gizlenir.** Müşteri, başka bir müşteriye gönderdiği transferin yanıtında yalnızca kendi bakiyesini görür; alıcı da gelen transferde göndericinin bakiyesini görmez. Alıcıyı doğrulamak için hesap numarasıyla yalnızca kimlik, hesap numarası, kısaltılmış ad ("Ayşe Y.") ve durum döner.
- **Şifreler BCrypt ile hashlenir.** Giriş hatası, e-posta mı şifre mi yanlış olduğunu belli etmez.
- **Oturum yoktur** (stateless JWT): CSRF ve çerez gerekmez.

## Şifre sıfırlama ("şifremi unuttum")

| Adım | Endpoint | Not |
|---|---|---|
| 1 | `POST /api/auth/forgot-password` `{"email": "..."}` | E-posta kayıtlı olsun olmasın **aynı** `200` yanıtı döner; kimin hesabı olduğu öğrenilemez |
| 2 | `POST /api/auth/reset-password/check` `{"token": "..."}` | Bağlantı hâlâ geçerli mi, telefon sorulacak mı (`phoneCheckRequired`) |
| 3 | `POST /api/auth/reset-password` `{"token": "...", "newPassword": "...", "phoneLast4": "..."}` | Yeni şifre 8–72 karakter |

- Bağlantı `FRONTEND_URL/reset-password?token=...` biçimindedir. **E-posta altyapısı olmadığı için** `PasswordResetNotifier` arayüzünün geliştirme gerçeklemesi (`LoggingPasswordResetNotifier`) bağlantıyı backend loguna yazar: `PASSWORD RESET LINK for ...`. Gerçek bir e-posta göndericisi bu arayüzün yeni bir gerçeklemesi olarak eklenir; başka kod değişmez.
- Token 256 bit rastgeledir; veritabanında yalnızca SHA-256 hash'i saklanır. Bağlantı 30 dakika geçerlidir, **bir kez** kullanılabilir ve aynı kullanıcı için yeni bir istek eskilerini geçersiz kılar. Aynı bağlantı aynı anda iki kez gönderilirse tek bir `UPDATE` hangisinin kazanacağına karar verir.
- Telefonu kayıtlı müşteriler ikinci doğrulama olarak telefonunun **son 4 hanesini** girer; 3 yanlış denemede bağlantı yanar. Yöneticiler ve telefonu olmayan müşteriler bu adımı atlar.

## Dışa aktarma (CSV / XLSX)

| Endpoint | Kim | Açıklama |
|---|---|---|
| `GET /api/export/all?format=&dataset=&from=&to=` | yönetici | Tüm müşteriler, hesaplar ve işlemler |
| `GET /api/export/customers/{id}?format=&dataset=&from=&to=` | yönetici veya müşteri kendisi | Bir müşterinin hesapları ve işlemleri |
| `GET /api/export/report?format=&period=&accountId=&from=&to=` | yönetici; müşteri yalnızca kendi `accountId`'siyle | Raporlar ekranında görünenin aynısı |

- `format=xlsx` (varsayılan) tek çalışma kitabı verir, her tablo bir sayfadır. `format=csv` için `/all` ve `/customers/{id}` uçlarında `dataset` zorunludur (`customers`, `accounts`, `transactions`; müşteri ucunda `accounts`, `transactions`); verilmezse `400` döner. `/report` ucunda CSV, tüm tabloları tek dosyada verir.
- **CSV Excel'de açılacak biçimdedir:** UTF-8 BOM (Türkçe karakterler), `;` ayracı, ondalık virgül. `=`, `+`, `-`, `@` ile başlayan metinlerin başına `'` eklenir (CSV formül enjeksiyonu koruması). **XLSX'te** metinler her zaman metin hücresidir, formül olarak yorumlanmaz.
- Tarihler UTC'dir; `from` / `to` uçları dahildir, `from` > `to` ise `400` döner. Müşteri dosyalarında karşı tarafın bakiyesi bulunmaz.
- Dosyalar `Content-Disposition: attachment` ve `Cache-Control: no-store` ile gelir.

## Örnek API istekleri

Aşağıdaki isteklerde `$MGR` yönetici, `$CUS` müşteri token'ıdır: giriş yanıtındaki `token` değerini kopyalayıp `export MGR=...` ile tanımlayın. Her isteğe `-H "Authorization: Bearer $TOKEN"` eklenir. Swagger'da sağ üstteki **Authorize** düğmesine token yapıştırılır. Windows cmd'de tırnak işaretleri sorun çıkarabilir; bu durumda Swagger arayüzünü, Postman'i veya Git Bash'i kullanın.

```bash
# Giriş (token'ı al)
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"manager@fintransfer.local","password":"Manager123!"}'

# [yönetici] Müşteri oluştur (şifre ile birlikte)
curl -X POST localhost:8080/api/customers -H 'Content-Type: application/json' -H "Authorization: Bearer $MGR" \
  -d '{"firstName":"Ayşe","lastName":"Yılmaz","email":"ayse@example.com","phone":"+905551112233","password":"Sifre1234"}'

# Müşteri girişi, sonra aynı müşteriye iki hesap aç (yönetici veya müşterinin kendisi açabilir)
curl -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"ayse@example.com","password":"Sifre1234"}'
curl -X POST localhost:8080/api/customers/1/accounts -H "Authorization: Bearer $CUS"
curl -X POST localhost:8080/api/customers/1/accounts -H "Authorization: Bearer $CUS"

# [müşteri] Para yatır
curl -X POST localhost:8080/api/transactions/deposit -H 'Content-Type: application/json' -H "Authorization: Bearer $CUS" \
  -d '{"accountId":1,"amount":500.00,"description":"Maaş"}'

# [müşteri] Para çek
curl -X POST localhost:8080/api/transactions/withdraw -H 'Content-Type: application/json' -H "Authorization: Bearer $CUS" \
  -d '{"accountId":1,"amount":100.00}'

# [müşteri] Transfer (Idempotency-Key zorunlu; aynı istek aynı anahtarla tekrar gönderilirse para bir kez taşınır)
curl -X POST localhost:8080/api/transactions/transfer -H 'Content-Type: application/json' -H "Authorization: Bearer $CUS" \
  -H 'Idempotency-Key: 6f1c2b1e-8a4d-4c43-9d57-2c6a9a1f0a11' \
  -d '{"sourceAccountId":1,"targetAccountId":2,"amount":150.00}'

# Bakiye
curl localhost:8080/api/accounts/1/balance -H "Authorization: Bearer $CUS"

# İşlem geçmişi: filtre + sayfalama + sıralama
curl 'localhost:8080/api/accounts/1/transactions?type=DEPOSIT&from=2026-01-01&to=2026-12-31&minAmount=10&sort=amount,desc&page=0&size=10' \
  -H "Authorization: Bearer $CUS"

# Müşteri bazlı geçmiş
curl 'localhost:8080/api/customers/1/transactions?status=FAILED' -H "Authorization: Bearer $CUS"

# [yönetici] Hatalı işlemi ters kayıtla düzelt
curl -X POST localhost:8080/api/transactions/3/reverse -H 'Content-Type: application/json' -H "Authorization: Bearer $MGR" \
  -d '{"description":"Yanlış hesaba gönderildi"}'

# [yönetici] Hesabı pasife al
curl -X PATCH localhost:8080/api/accounts/2/status -H 'Content-Type: application/json' -H "Authorization: Bearer $MGR" \
  -d '{"status":"INACTIVE"}'

# [yönetici] Raporlar
curl 'localhost:8080/api/reports/summary?from=2026-01-01&to=2026-12-31' -H "Authorization: Bearer $MGR"
curl 'localhost:8080/api/reports/periodic?period=DAILY' -H "Authorization: Bearer $MGR"      # DAILY | WEEKLY | MONTHLY
curl 'localhost:8080/api/reports/accounts/1' -H "Authorization: Bearer $MGR"

# Dışa aktarma (-o ile dosyaya kaydedilir)
curl -o tum-veriler.xlsx 'localhost:8080/api/export/all?format=xlsx' -H "Authorization: Bearer $MGR"
curl -o islemler.csv 'localhost:8080/api/export/all?format=csv&dataset=transactions' -H "Authorization: Bearer $MGR"
curl -o hesap-raporu.xlsx 'localhost:8080/api/export/report?format=xlsx&period=DAILY&accountId=1' -H "Authorization: Bearer $CUS"

# Şifremi unuttum (bağlantı backend loguna yazılır), sonra yeni şifre
curl -X POST localhost:8080/api/auth/forgot-password -H 'Content-Type: application/json' \
  -d '{"email":"ayse@example.com"}'
curl -X POST localhost:8080/api/auth/reset-password -H 'Content-Type: application/json' \
  -d '{"token":"<logdaki bağlantıdaki token>","newPassword":"YeniSifre123","phoneLast4":"2233"}'
```

## Endpoint özeti

| Grup | Endpoint |
|---|---|
| Auth | `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/forgot-password`, `POST /api/auth/reset-password/check`, `POST /api/auth/reset-password` |
| Customers | `POST /api/customers`, `PUT /api/customers/{id}`, `PUT /api/customers/{id}/password`, `GET /api/customers`, `GET /api/customers/{id}`, `GET\|POST /api/customers/{id}/accounts`, `GET /api/customers/{id}/transactions` |
| Accounts | `GET /api/accounts/lookup/{accountNumber}`, `GET /api/accounts/{id}`, `GET /api/accounts/{id}/balance`, `PATCH /api/accounts/{id}/status`, `GET /api/accounts/{id}/transactions` |
| Transactions | `POST /api/transactions/deposit\|withdraw\|transfer`, `POST /api/transactions/{id}/reverse`, `GET /api/transactions/{id}`, `GET /api/transactions/reference/{ref}` |
| Reports | `GET /api/reports/summary`, `GET /api/reports/periodic`, `GET /api/reports/accounts/{id}` |
| Export | `GET /api/export/all`, `GET /api/export/customers/{id}`, `GET /api/export/report` |

Giriş, şifre sıfırlama, Swagger ve sağlık uçları dışındaki tüm endpoint'ler token ister.

## HTTP durum kodları

| Durum | Anlamı |
|---|---|
| 201 | İşlem / kayıt oluşturuldu |
| 200 | Aynı `Idempotency-Key` ile tekrarlanan istek: ilk sonuç döner, `Idempotent-Replayed: true` başlığı eklenir, para taşınmaz |
| 400 | Doğrulama hatası, geçersiz tutar, aynı hesaba transfer, eksik `Idempotency-Key`, geçersiz format / parametre, geçersiz veya süresi dolmuş şifre sıfırlama bağlantısı, yanlış telefon doğrulaması |
| 401 | Token yok / geçersiz / süresi dolmuş, ya da e-posta veya şifre hatalı |
| 403 | Rolün bu işleme yetkisi yok ya da kayıt başka bir müşteriye ait |
| 404 | Müşteri / hesap / işlem bulunamadı |
| 409 | E-posta zaten kayıtlı, idempotency anahtarı farklı içerikle kullanıldı, işlem zaten reverse edildi |
| 422 | Yetersiz bakiye, pasif hesap (işlem `FAILED` olarak kaydedilir) |
| 503 | Hesap kilidi zamanında alınamadı (`Retry-After: 1`) |

Tüm hatalar aynı gövdeyi döner: `timestamp`, `status`, `code`, `message`, `path`, `fieldErrors`.

## Mimari ve teknik tercihler

### Katmanlar

```
controller  →  service  →  repository  →  PostgreSQL
   │              │
   dto            entity / mapper / enums / exception
```

- **controller:** yalnızca HTTP (doğrulama, status kodu, yetki anotasyonları, Swagger açıklaması). İş mantığı yoktur.
- **service:** iş kuralları ve transaction sınırları.
- **repository:** Spring Data arayüzleri; filtreler `Specification`, raporlar düz SQL (`ReportRepository`).
- **security:** JWT üretimi / doğrulaması, `AccessGuard` (sahiplik kontrolü), ilk yönetici oluşturma.
- entity API'ye asla dönmez; request ve response DTO'ları ayrıdır (`record`).

### Para hareketi nasıl çalışır

Deposit, withdraw, transfer ve reversal aynı işlemin varyasyonlarıdır: kaynak hesaptan (varsa) düş, hedef hesaba (varsa) ekle. Hepsi `TransactionExecutor.execute` içinde tek bir veritabanı transaction'ında çalışır:

1. İlgili hesaplar **id sırasına göre** `PESSIMISTIC_WRITE` ile kilitlenir. A→B ve B→A transferleri aynı anda gelse de ikisi de önce küçük id'yi kilitler; sıraya girerler, deadlock oluşmaz.
2. Idempotency anahtarı kilit altında tekrar kontrol edilir.
3. İş kuralları güncel (kilitli) durum üzerinde kontrol edilir: hesaplar aktif mi, bakiye yeterli mi.
4. Ledger kaydı `PENDING` olarak yazılır, bakiyeler değişir, kayıt `SUCCESS` olur. Herhangi bir hata → tüm transaction rollback.

### Neden `TransactionService` ve `TransactionExecutor` ayrı?

`TransactionService` bilerek `@Transactional` değildir. Bir iş kuralı işlemi reddettiğinde Executor transaction'ı geri alınır; ondan sonra reddedilen deneme `FailedTransactionRecorder` ile **yeni bir transaction'da** `FAILED` kayıt olarak yazılır. Tek transaction'da yapılsaydı ya `FAILED` kaydı rollback ile kaybolurdu ya da bakiye değişiklikleri commit edilmek zorunda kalırdı. Bir `FAILED` kaydı hiçbir zaman bakiye değişikliği taşımaz.

Hangi hatalar `FAILED` olarak kaydedilir? Mevcut hesaplar üzerindeki reddedilen işlemler (yetersiz bakiye, pasif hesap). Hiç işlem sayılmayanlar (geçersiz tutar, aynı hesaba transfer, bulunamayan hesap) kaydedilmez.

### Idempotency

- `Idempotency-Key` başlığı transferde zorunlu, diğer işlemlerde isteğe bağlıdır.
- Anahtar veritabanında `UNIQUE`'tir. Aynı anahtar + aynı içerik → ilk sonuç döner (`200`, para taşınmaz). Aynı anahtar + farklı içerik (tutar, hesaplar, tür) → `409`.
- Eşzamanlı iki istek aynı anahtarla gelirse biri kilit bekler, sonra ilk sonucu görür; unique index son güvence olarak ikinciyi engeller.
- Başarısız (`FAILED`) bir isteğin aynı anahtarla tekrarı kayıtlı başarısızlığı döner. Düzeltilmiş bir istek için yeni anahtar kullanılmalıdır.

### Ters kayıt (reversal)

Finansal kayıtlar silinmez ve `SUCCESS` olduktan sonra değiştirilmez (veritabanı trigger'ı ile zorunlu). Hata düzeltmek için `POST /api/transactions/{id}/reverse` para akışını tersine çeviren yeni bir `REVERSAL` kaydı ekler. Yalnızca `SUCCESS` olan, kendisi reversal olmayan ve daha önce reverse edilmemiş işlemler geri alınabilir. Reversal da diğer işlemler gibi başarısız olabilir (ör. para artık hesapta değilse); başarısız bir reversal denemesi sonraki denemeyi engellemez.

## Veritabanı şeması ve migration

Şemanın sahibi Flyway'dir; Hibernate yalnızca doğrular (`ddl-auto: validate`). Uygulama her açıldığında uygulanmamış migration'lar sırayla çalışır, boş bir veritabanı ilk açılışta tamamen kurulur.

| Dosya | İçerik |
|---|---|
| `V1__init_schema.sql` | `customers`, `accounts`, `transactions` tabloları, kısıtlar, indeksler, hesap numarası sequence'i, finansal kayıt koruma trigger'ı |
| `V2__users.sql` | Giriş hesapları (`users`, roller) |
| `V3__password_reset_tokens.sql` | Şifre sıfırlama token'ları (yalnızca hash) |
| `V4__password_reset_attempts.sql` | Yanlış telefon doğrulaması sayacı |
| `V5__token_hash_varchar.sql` | `token_hash` kolon tipinin Hibernate doğrulamasıyla uyumlu hale getirilmesi |

**Kural:** Uygulanmış bir migration dosyası asla düzenlenmez (Flyway checksum tutar); değişiklik her zaman yeni bir sürüm dosyasıyla yapılır.

| Güvence | Mekanizma |
|---|---|
| Para tipi | `NUMERIC(19,2)` ↔ `BigDecimal` |
| Negatif bakiye olamaz | `CHECK (balance >= 0)` |
| Tutar > 0 | `CHECK (amount > 0)` |
| Kaynak ≠ hedef | `CHECK (source_account_id <> target_account_id)` |
| İşlem türü ile hesap uyumu | `CHECK` (deposit'te kaynak yok, withdraw'da hedef yok, ...) |
| Benzersiz referans / idempotency anahtarı / hesap no / e-posta | `UNIQUE` (e-posta için `LOWER(email)` unique index) |
| Bir işlem en fazla bir kez reverse edilir | kısmi `UNIQUE` index (`FAILED` olanlar hariç) |
| Kayıtlar silinemez / sonuçlanmış kayıt değişmez | `BEFORE UPDATE OR DELETE` trigger |
| Hesap numarası çakışmaz | `SEQUENCE` |
| Sorgu performansı | `(source_account_id, created_at)`, `(target_account_id, created_at)`, `created_at` index'leri |

Uygulama bir kuralı atlasa bile veritabanı geçersiz veriyi reddeder.

## Raporlama tanımları

Tutarlar yalnızca `SUCCESS` işlemleri sayar. **Giriş** = sisteme dışarıdan para girişi (kaynak hesabı olmayan işlemler), **çıkış** = sistemden para çıkışı (hedef hesabı olmayan işlemler), **transfer hacmi** = iki hesap arası hareket. Günlük / haftalık (Pazartesi başlangıçlı) / aylık gruplama PostgreSQL `date_trunc` ile UTC'de yapılır. Filtre ve rapor tarihleri UTC'dir ve uçlar dahildir.

## Sık karşılaşılan sorunlar

| Belirti | Çözüm |
|---|---|
| `no configuration file provided: not found` | Komutu `fintransfer-backend` klasöründe çalıştırın (`docker-compose.yml` orada). |
| `port is already allocated` / 5432 dolu (bilgisayarınızda başka bir PostgreSQL var) | Compose'u başka bir portla başlatın: bash `POSTGRES_PORT=5433 docker compose up -d postgres`, PowerShell `$env:POSTGRES_PORT=5433`, cmd `set POSTGRES_PORT=5433` (sonra aynı terminalde `docker compose ...`). Testleri de aynı terminalde çalıştırın. Backend'i Docker'da çalıştırıyorsanız etkilenmez; `mvn spring-boot:run` için `DB_URL`'i yeni porta çevirin. |
| 8080 dolu | Aynı anda hem Docker'daki hem IDE / `mvn` ile başlatılan backend çalışıyordur; birini durdurun. |
| `No PostgreSQL for the integration tests` | `docker compose up -d postgres` ile veritabanını başlatıp testi yeniden çalıştırın. |
| `Migration checksum mismatch` | Uygulanmış bir migration dosyası değiştirilmiştir. Yerel geliştirme veritabanında `docker compose down -v` ile sıfırlayıp yeniden başlatın. |
| Kod değişti ama Docker'daki backend eski | `docker compose --profile app up --build` ile imajı yeniden derleyin. |
| Windows cmd'de curl komutları çalışmıyor | Tırnak sorunudur; Swagger, Postman veya Git Bash kullanın. |

## Bilinçli olarak yapılmayanlar veya yapılmayanlar

- **Giriş yapmış müşterinin kendi şifresini değiştirmesi** yoktur; şifre "şifremi unuttum" akışıyla veya yönetici tarafından sıfırlanır.
- **E-posta gönderimi yoktur:** sıfırlama bağlantısı backend loguna yazılır (`PasswordResetNotifier` arayüzüyle gerçek bir göndericiye geçilebilir).
- **Hız sınırı ve hesap kilitleme yoktur:** `forgot-password` ve `login` uçlarında istek sınırı uygulanmaz (yalnızca sıfırlama bağlantısındaki telefon doğrulaması 3 denemeyle sınırlıdır).
- **Token yenileme yoktur;** token süresi dolunca yeniden giriş yapılır.
- **Çoklu para birimi yoktur** (tüm tutarlar tek para biriminde).
- **Bakiye gizleme arayüz özelliğidir;** API, yetkili kullanıcıya bakiyeyi olduğu gibi döner.
- **Demo yönetici bilgisi** geliştirme içindir; gerçek kullanımda `MANAGER_EMAIL`, `MANAGER_PASSWORD` ve `JWT_SECRET` değiştirilmelidir.
- **Dışa aktarılan dosyalarda tarihler UTC'dir.**
