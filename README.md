# FinTransfer: Finansal İşlem ve Para Transferi Sistemi

Müşteri ve hesap yönetimi, para yatırma / çekme / transfer, işlem geçmişi ve raporlama sunan bir REST API (backend) ve bu API'yi kullanan sade bir web arayüzü (frontend).

Projenin ağırlığı backend'dedir: para hareketlerinin **tutarlı, eşzamanlılığa dayanıklı ve izlenebilir** olması hedeflenmiştir.

## Proje yapısı

```
fintransfer/
├── backend/    Java 21, Spring Boot, PostgreSQL, Flyway, Docker
└── frontend/   React, TypeScript, Vite
```

Her klasörün kendi README dosyası vardır (ayrıntılı kurulum ve test bilgisi için).

## Teknolojiler

**Backend:** Java 21, Spring Boot 3.5, Spring Data JPA / Hibernate, PostgreSQL 16 (`NUMERIC` para tipi), Flyway, Bean Validation, Springdoc OpenAPI (Swagger), JUnit 5, Mockito, Testcontainers, Docker ve Docker Compose.

**Frontend:** React 18, TypeScript, Vite.

## Özellikler

- **Müşteri:** oluşturma, güncelleme, listeleme (e-posta benzersiz).
- **Hesap:** bir müşterinin birden fazla hesabı olabilir, hesap numarası benzersiz ve otomatik üretilir, aktif/pasif durumu vardır. Pasif hesapta finansal işlem yapılamaz.
- **İşlemler:** para yatırma, para çekme, hesaplar arası transfer. Her işlemin benzersiz referansı ve durumu (`PENDING`, `SUCCESS`, `FAILED`) vardır. Başarısız işlemler de kayıt altına alınır.
- **İşlem geçmişi:** hesap veya müşteri bazlı; tarih, tür, durum ve tutar filtreleri; sıralama; sayfalama; detay sorgulama.
- **İptal (ters kayıt):** İşlemler fiziksel olarak silinmez. İptal, para akışı ters çevrilmiş yeni bir `REVERSAL` kaydı olarak yapılır, orijinal kayıt değişmez.
- **Raporlar:** toplam giriş/çıkış, transfer hacmi, günlük/haftalık/aylık özet, hesap hareket raporu, başarılı/başarısız işlem sayıları.

## İş kuralları

- Tutar sıfırdan büyük olmalı (en fazla 2 ondalık basamak).
- Yetersiz bakiye varsa çekim ve transfer reddedilir; bakiye hiçbir zaman negatif olamaz.
- Pasif hesapla işlem yapılamaz.
- Aynı hesaba transfer yapılamaz.
- Her işlemin referansı benzersizdir.

## Teknik tercihler

- **Katmanlı mimari:** controller, service, repository, entity, dto, mapper, exception, config. Entity'ler API'ye doğrudan açılmaz, DTO kullanılır. Hatalar tek bir global exception handler'da standart bir JSON gövdesiyle döner.
- **Para tipi:** Kodda `BigDecimal`, veritabanında `NUMERIC`. Kayan noktalı sayı kullanılmaz.
- **Atomik transfer:** Bir transfer tek bir veritabanı transaction'ında yapılır; ortada hata olursa borçlandırma dahil her şey geri alınır.
- **Eşzamanlılık:** Hesap satırları pessimistic lock ile kilitlenir. Transferde iki hesap her zaman artan `id` sırasıyla kilitlenir, böylece iki zıt yönlü transfer birbirini kilitleyemez (deadlock). Ek güvenlik için hesapta `@Version` vardır.
- **Idempotency:** İstekler `Idempotency-Key` başlığıyla tekrar güvenli hale gelir. Aynı anahtar ve aynı içerikle gelen istek parayı ikinci kez hareket ettirmez, ilk sonucu döndürür (`200` ve `Idempotent-Replayed: true`). Aynı anahtar farklı içerikle gelirse `409` döner. Transferde bu başlık zorunludur.
- **Veritabanı güvenceleri:** Bakiye ≥ 0, tutar > 0, kaynak ≠ hedef gibi kurallar `CHECK` kısıtlarıyla veritabanında da uygulanır. Bir veritabanı tetikleyicisi, finansal kayıtların silinmesini ve tamamlandıktan sonra değiştirilmesini engeller.
- **Şema yönetimi:** Flyway ile sürümlü migration. Hibernate otomatik şema üretimi kapalıdır (`ddl-auto: validate`).
- **Başarısız işlemlerin kaydı:** Ana transaction geri alındığında bile `FAILED` kaydı ayrı bir transaction'da (`REQUIRES_NEW`) yazılır.
- **Raporlar:** Toplamlar veritabanında SQL ile hesaplanır (tüm veriyi belleğe çekmez). Tarihler UTC'dir.

## Çalıştırma

Gereksinimler: Java 21, Maven, Node.js 18+ ve Docker.

### 1. Veritabanı ve backend

```bash
cd backend
docker compose up -d postgres
mvn spring-boot:run
```

Backend `http://localhost:8080` adresinde çalışır.

Backend'i de Docker'da çalıştırmak için:

```bash
cd backend
docker compose --profile app up --build
```

### 2. Frontend

```bash
cd frontend
npm install
npm run dev
```

Arayüz `http://localhost:5173` adresinde açılır. İstekler Vite üzerinden `/api` yoluyla backend'e iletilir.

### Swagger

Tüm endpoint'ler Swagger üzerinden denenebilir:

**http://localhost:8080/swagger-ui/index.html**

## Testler

```bash
cd backend
mvn test      # unit testler (veritabanı gerektirmez)
mvn verify    # unit + entegrasyon testleri (gerçek PostgreSQL ile)
```

Entegrasyon testleri H2 yerine gerçek PostgreSQL üzerinde çalışır; satır kilitleri, kısıtlar ve tetikleyiciler üretimdeki gibi davranmalıdır. Kapsam: iş kuralları, atomiklik ve rollback, eşzamanlı transferler (bakiye ve toplam para korunumu, deadlock olmaması), idempotency, işlem geçmişi filtreleri, raporlar ve HTTP katmanı.

## API özeti

| Metot | Yol | Açıklama |
|---|---|---|
| POST | `/api/customers` | Müşteri oluştur |
| GET | `/api/customers` | Müşterileri listele (sayfalı) |
| GET / PUT | `/api/customers/{id}` | Müşteri getir / güncelle |
| POST / GET | `/api/customers/{id}/accounts` | Hesap aç / müşterinin hesapları |
| GET | `/api/customers/{id}/transactions` | Müşteri işlem geçmişi |
| GET | `/api/accounts/{id}` | Hesap detayı |
| GET | `/api/accounts/{id}/balance` | Bakiye sorgula |
| PATCH | `/api/accounts/{id}/status` | Hesabı aktif/pasif yap |
| GET | `/api/accounts/{id}/transactions` | Hesap işlem geçmişi |
| POST | `/api/transactions/deposit` | Para yatır |
| POST | `/api/transactions/withdraw` | Para çek |
| POST | `/api/transactions/transfer` | Transfer (`Idempotency-Key` zorunlu) |
| POST | `/api/transactions/{id}/reverse` | Ters kayıtla iptal |
| GET | `/api/transactions/{id}` | İşlem detayı |
| GET | `/api/transactions/reference/{reference}` | Referansla işlem sorgula |
| GET | `/api/reports/summary` | Genel özet |
| GET | `/api/reports/periodic` | Günlük / haftalık / aylık rapor |
| GET | `/api/reports/accounts/{id}` | Hesap hareket raporu |

Geçmiş uç noktalarında `from`, `to`, `type`, `status`, `minAmount`, `maxAmount`, `page`, `size`, `sort` parametreleri kullanılabilir.

## Örnek istekler

Müşteri oluştur:

```bash
curl -X POST http://localhost:8080/api/customers \
  -H "Content-Type: application/json" \
  -d '{"firstName":"Ayşe","lastName":"Yılmaz","email":"ayse@example.com","phone":"+905551112233"}'
```

Hesap aç:

```bash
curl -X POST http://localhost:8080/api/customers/1/accounts
```

Para yatır:

```bash
curl -X POST http://localhost:8080/api/transactions/deposit \
  -H "Content-Type: application/json" \
  -d '{"accountId":1,"amount":500.00,"description":"Maaş"}'
```

Transfer:

```bash
curl -X POST http://localhost:8080/api/transactions/transfer \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: 7c9e6679-7425-40de-944b-e07fc1f90ae7" \
  -d '{"sourceAccountId":1,"targetAccountId":2,"amount":120.50,"description":"Kira"}'
```

İşlem geçmişi (başarısız işlemler, en yeni önce):

```bash
curl "http://localhost:8080/api/accounts/1/transactions?status=FAILED&sort=createdAt,desc&page=0&size=10"
```

Windows `cmd` kullanıyorsanız tırnak işaretleri sorun çıkarabilir; bu durumda Swagger arayüzünü veya Postman kullanın.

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
| 400 | Doğrulama hatası, geçersiz tutar, aynı hesaba transfer |
| 404 | Müşteri, hesap veya işlem bulunamadı |
| 409 | E-posta zaten kayıtlı, idempotency anahtarı çakışması, işlem iptal edilemez |
| 422 | Yetersiz bakiye, hesap pasif |
| 503 | Kayıt başka bir işlem tarafından meşgul (daha sonra tekrar denenir) |

## Dizin yapısı (backend)

```
backend/src/main/java/com/fintransfer/
├── controller/   REST uç noktaları
├── service/      iş kuralları, transaction yönetimi
├── repository/   veri erişimi, rapor sorguları
├── entity/       JPA varlıkları
├── dto/          istek / yanıt modelleri
├── mapper/       entity ↔ DTO dönüşümü
├── exception/    iş hataları, global exception handler
├── config/       OpenAPI, saat yapılandırması
└── enums/
```
