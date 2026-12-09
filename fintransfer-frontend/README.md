# FinTransfer Frontend

Backend'in islevlerini kullanmak icin sade bir React + TypeScript + Vite arayuzu. Iki rol icin iki ayri arayuz vardir;
hangisinin acilacagini giris yapan kullanicinin rolu belirler.

| Rol | Sekmeler |
|---|---|
| Hesap yoneticisi | Musteriler (olusturma, duzenleme, sifre belirleme), Hesaplar (acma, aktif/pasif, bakiye), Gecmis (tum musteriler, ters kayit), Raporlar (ozet, donemsel, hesap hareketi) |
| Musteri | Hesaplarim, Islemler (yatir, cek, kendi hesaplari arasi veya baska musteriye transfer), Gecmis (yalnizca kendisinin), Raporlar (yalnizca kendi hesap hareketi) |

Yetkiyi backend uygular; arayuzun sekmeleri gizlemesi sadece kullanim kolayligidir.

## Calistirma

Gereksinim: Node.js 18+ ve calisan backend (http://localhost:8080).

    npm install
    npm run dev

Tarayicida: http://localhost:5173

Ilk giris (backend'in olusturdugu yonetici): `manager@fintransfer.local` / `Manager123!`
Musteri girisi icin once yonetici olarak bir musteri olusturulur (sifresiyle birlikte).

Istekler `/api` yoluyla Vite uzerinden backend'e iletilir (CORS ayari gerekmez).
Backend baska adreste ise `.env.local` dosyasina `VITE_API_TARGET=http://host:port` yazin.

## Notlar

- Oturum token'i `sessionStorage` icinde tutulur (sekme kapaninca biter). Token suresi dolarsa giris ekranina donulur.
- Her para hareketi icin otomatik `Idempotency-Key` gonderilir; cift tiklama veya ag hatasi sonrasi ayni istek tekrarlanirsa backend parayi ikinci kez hareket ettirmez.
- Baska musteriye transferde alici hesap numarasiyla dogrulanir; yalnizca kisaltilmis ad gorunur (ornek: "Ayse Y.").
- Derleme kontrolu: `npm run build`
