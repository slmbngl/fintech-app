import { useCallback, useEffect, useState } from 'react'
import { get, post, qs } from '../api'
import type { Page, Transaction } from '../types'
import { Badge, dateTime, errorText, money, newKey, NoticeBox, type Directory, type Notice } from '../util'

type Scope = 'account' | 'customer'

export default function History({ dir, manager }: { dir: Directory; manager: boolean }) {
  const [scope, setScope] = useState<Scope>('account')
  const [id, setId] = useState('')
  const [f, setF] = useState({ type: '', status: '', from: '', to: '', minAmount: '', maxAmount: '' })
  const [sort, setSort] = useState('createdAt')
  const [dirn, setDirn] = useState('desc')
  const [size, setSize] = useState(10)
  const [pageNo, setPageNo] = useState(0)
  const [data, setData] = useState<Page<Transaction> | null>(null)
  const [notice, setNotice] = useState<Notice>(null)

  const load = useCallback(async () => {
    if (!id) { setData(null); return }
    const base = scope === 'account' ? `/api/accounts/${id}/transactions` : `/api/customers/${id}/transactions`
    try {
      setData(await get<Page<Transaction>>(base + qs({ ...f, page: pageNo, size, sort: `${sort},${dirn}` })))
    } catch (e) {
      setData(null)
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }, [scope, id, f, pageNo, size, sort, dirn])

  useEffect(() => { void load() }, [load])

  const setFilter = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) => {
    setF({ ...f, [k]: e.target.value })
    setPageNo(0)
  }

  async function reverse(t: Transaction) {
    const reason = window.prompt(`${t.reference} işlemi iptal edilsin mi? (ters kayıt oluşturulur) Açıklama:`, '')
    if (reason === null) return
    try {
      const r = await post<Transaction>(`/api/transactions/${t.id}/reverse`, { description: reason.trim() === '' ? null : reason }, newKey())
      setNotice({ kind: 'ok', text: `Ters kayıt oluşturuldu: ${r.data.reference} (${r.data.status})` })
      await load()
      await dir.reload()
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
      await load()
    }
  }

  const options =
    scope === 'account'
      ? dir.accounts.map((a) => ({ v: a.id, l: `#${a.id} · ${a.accountNumber} · ${a.owner}` }))
      : dir.customers.map((c) => ({ v: c.id, l: `#${c.id} · ${c.firstName} ${c.lastName}` }))

  return (
    <section className="card">
      <h2>İşlem geçmişi</h2>
      <div className="grid">
        <label>Görünüm
          <select value={scope} onChange={(e) => { setScope(e.target.value as Scope); setId(''); setPageNo(0) }}>
            <option value="account">Hesap bazlı</option>
            <option value="customer">Müşteri bazlı</option>
          </select>
        </label>
        <label>{scope === 'account' ? 'Hesap' : 'Müşteri'}
          <select value={id} onChange={(e) => { setId(e.target.value); setPageNo(0); setNotice(null) }}>
            <option value="">Seçin</option>
            {options.map((o) => <option key={o.v} value={o.v}>{o.l}</option>)}
          </select>
        </label>
        <label>Tür
          <select value={f.type} onChange={setFilter('type')}>
            <option value="">Hepsi</option>
            {['DEPOSIT', 'WITHDRAWAL', 'TRANSFER', 'REVERSAL'].map((t) => <option key={t}>{t}</option>)}
          </select>
        </label>
        <label>Durum
          <select value={f.status} onChange={setFilter('status')}>
            <option value="">Hepsi</option>
            {['PENDING', 'SUCCESS', 'FAILED'].map((t) => <option key={t}>{t}</option>)}
          </select>
        </label>
        <label>Başlangıç<input type="date" value={f.from} onChange={setFilter('from')} /></label>
        <label>Bitiş<input type="date" value={f.to} onChange={setFilter('to')} /></label>
        <label>Min tutar<input type="number" step="0.01" value={f.minAmount} onChange={setFilter('minAmount')} /></label>
        <label>Max tutar<input type="number" step="0.01" value={f.maxAmount} onChange={setFilter('maxAmount')} /></label>
        <label>Sıralama
          <select value={sort} onChange={(e) => setSort(e.target.value)}>
            <option value="createdAt">Tarih</option>
            <option value="amount">Tutar</option>
            <option value="type">Tür</option>
            <option value="status">Durum</option>
          </select>
        </label>
        <label>Yön
          <select value={dirn} onChange={(e) => setDirn(e.target.value)}>
            <option value="desc">Azalan</option>
            <option value="asc">Artan</option>
          </select>
        </label>
        <label>Sayfa boyutu
          <select value={size} onChange={(e) => { setSize(Number(e.target.value)); setPageNo(0) }}>
            {[5, 10, 20, 50].map((n) => <option key={n}>{n}</option>)}
          </select>
        </label>
      </div>
      <NoticeBox notice={notice} />
      {!id && <p className="muted">Geçmişi görmek için bir {scope === 'account' ? 'hesap' : 'müşteri'} seçin.</p>}
      {data && (
        <>
          <div className="table-wrap">
          <table>
            <thead>
              <tr><th>Tarih</th><th>Referans</th><th>Tür</th><th>Durum</th><th>Tutar</th><th>Gönderen</th><th>Alıcı</th><th>Açıklama / Hata</th><th></th></tr>
            </thead>
            <tbody>
              {data.content.map((t) => (
                <tr key={t.id}>
                  <td>{dateTime(t.createdAt)}</td>
                  <td>{t.reference}{t.reversalOfId ? <div className="muted">#{t.reversalOfId} iptali</div> : null}</td>
                  <td>{t.type}</td>
                  <td><Badge value={t.status} /></td>
                  <td className="num">{money(t.amount)}</td>
                  <td>{t.sourceAccountId ?? '—'}</td>
                  <td>{t.targetAccountId ?? '—'}</td>
                  <td>{t.status === 'FAILED' ? <span className="err">{t.failureCode}: {t.failureReason}</span> : t.description ?? ''}</td>
                  <td>{manager && t.status === 'SUCCESS' && t.type !== 'REVERSAL' && <button className="link" onClick={() => reverse(t)}>Ters kayıt</button>}</td>
                </tr>
              ))}
              {data.content.length === 0 && <tr><td colSpan={9} className="muted">Kayıt bulunamadı.</td></tr>}
            </tbody>
          </table>
          </div>
          <div className="pager">
            <button className="secondary" disabled={data.first} onClick={() => setPageNo(pageNo - 1)}>‹ Önceki</button>
            <span>Sayfa {data.totalPages === 0 ? 0 : data.page + 1} / {data.totalPages} · toplam {data.totalElements} kayıt</span>
            <button className="secondary" disabled={data.last} onClick={() => setPageNo(pageNo + 1)}>Sonraki ›</button>
          </div>
        </>
      )}
    </section>
  )
}
