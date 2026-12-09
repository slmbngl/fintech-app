# FinTransfer Frontend

Backend'in tum islevlerini kullanmak icin sade bir React + TypeScript + Vite arayuzu.

Sekmeler: Musteriler, Hesaplar (acma, aktif/pasif, bakiye), Islemler (yatir, cek, transfer), Gecmis (filtre, siralama, sayfalama, ters kayit), Raporlar.

## Calistirma

Gereksinim: Node.js 18+ ve calisan backend (http://localhost:8080).

    npm install
    npm run dev

Tarayicida: http://localhost:5173

Istekler `/api` yoluyla Vite uzerinden backend'e iletilir (CORS ayari gerekmez).
Backend baska adresteyse `.env.local` dosyasina `VITE_API_TARGET=http://host:port` yazin.

## Notlar

- Her para hareketi icin otomatik `Idempotency-Key` gonderilir; cift tiklama veya ag hatasi sonrasi ayni istek tekrarlanirsa backend parayi ikinci kez hareket ettirmez.
- Tutarlar metin olarak gonderilir, ekranda 2 haneli gosterilir. Tarihler raporlarda UTC'dir.
- Derleme kontrolu: `npm run build`
