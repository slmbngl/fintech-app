import { useState } from 'react'
import { post } from '../api'
import type { Account } from '../types'
import { Badge, dateTime, errorText, money, NoticeBox, type Directory, type Notice } from '../util'

const MASK = '*****'

export default function MyAccounts({ dir }: { dir: Directory }) {
  const me = dir.customers[0]
  const total = dir.accounts.reduce((sum, a) => sum + a.balance, 0)
  const [notice, setNotice] = useState<Notice>(null)
  const [busy, setBusy] = useState(false)
  // Bakiyeler varsayilan olarak gizli; sayfadan cikinca yeniden gizlenir. Yeni acilan hesap da gizli baslar.
  const [revealed, setRevealed] = useState<Set<number>>(new Set())

  const allShown = dir.accounts.length > 0 && dir.accounts.every((a) => revealed.has(a.id))

  function toggleOne(id: number) {
    setRevealed((prev) => {
      const next = new Set(prev)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  function toggleAll() {
    setRevealed(allShown ? new Set() : new Set(dir.accounts.map((a) => a.id)))
  }

  async function openAccount() {
    if (!me || busy) return
    setBusy(true)
    setNotice(null)
    try {
      const r = await post<Account>(`/api/customers/${me.id}/accounts`)
      setNotice({ kind: 'ok', text: `Yeni hesabınız açıldı: ${r.data.accountNumber}` })
      await dir.reload()
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      {me && (
        <section className="card">
          <h2>Merhaba, {me.firstName} {me.lastName}</h2>
          <p className="muted">{me.email}{me.phone ? ` · ${me.phone}` : ''}</p>
          <div className="stats">
            <div className="stat"><div className="stat-label">Hesap sayısı</div><div className="stat-value">{dir.accounts.length}</div></div>
                        <div className="stat" style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
              <div>
                <div className="stat-label">Toplam bakiye</div>
                <div className="stat-value">{allShown ? money(total) : MASK}</div>
              </div>
              <button className="link" onClick={toggleAll} disabled={dir.accounts.length === 0}>
                {allShown ? 'Tümünü gizle' : 'Tümünü göster'}
              </button>
            </div>
          </div>
        </section>
      )}
      <section className="card">
        <h2>Hesaplarım</h2>
        <div className="row">
          <button onClick={openAccount} disabled={busy || !me}>{busy ? 'Açılıyor…' : 'Yeni hesap aç'}</button>
        </div>
        <NoticeBox notice={notice} />
        <table>
          <thead><tr><th>Hesap no</th><th>Bakiye</th><th>Durum</th><th>Açılış</th><th></th></tr></thead>
          <tbody>
            {dir.accounts.map((a) => (
              <tr key={a.id}>
                <td>{a.accountNumber}</td>
                <td style={{ fontVariantNumeric: 'tabular-nums' }}>{revealed.has(a.id) ? money(a.balance) : MASK}</td>
                <td><Badge value={a.status} /></td>
                <td>{dateTime(a.createdAt)}</td>
                <td className="actions">
                  <button className="link" onClick={() => toggleOne(a.id)}>
                    {revealed.has(a.id) ? 'Bakiyeyi gizle' : 'Bakiyeyi göster'}
                  </button>
                </td>
              </tr>
            ))}
            {dir.accounts.length === 0 && <tr><td colSpan={5} className="muted">Henüz hesabınız yok. "Yeni hesap aç" ile ilk hesabınızı oluşturabilirsiniz.</td></tr>}
          </tbody>
        </table>
      </section>
    </>
  )
}