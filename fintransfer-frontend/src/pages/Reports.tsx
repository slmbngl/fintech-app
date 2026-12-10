import { useState } from 'react'
import { download, get, qs } from '../api'
import type { AccountMovement, Page, PeriodReport, Summary, Transaction } from '../types'
import { dateTime, errorText, money, NoticeBox, type Directory, type Notice } from '../util'

export default function Reports({ dir, manager }: { dir: Directory; manager: boolean }) {
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [period, setPeriod] = useState('DAILY')
  const [accountId, setAccountId] = useState('')
  const [summary, setSummary] = useState<Summary | null>(null)
  const [periodic, setPeriodic] = useState<PeriodReport | null>(null)
  const [movement, setMovement] = useState<AccountMovement | null>(null)
  const [notice, setNotice] = useState<Notice>(null)

    // Son "Raporları getir" anındaki filtre: dosya, ekrandakiyle birebir aynı olsun diye bunu kullanırız.
  const [applied, setApplied] = useState<{ from: string; to: string; period: string; accountId: string } | null>(null)
  const [busy, setBusy] = useState(false)
  const [txs, setTxs] = useState<Page<Transaction> | null>(null)
  async function exportReport(format: 'xlsx' | 'csv') {
    if (!applied) return
    setBusy(true)
    setNotice(null)
    try {
      await download('/api/export/report' + qs({ format, ...applied }), 'rapor.' + format)
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    } finally {
      setBusy(false)
    }
  }
  
    async function run() {
    setNotice(null)
    setApplied(null)
    if (!manager && !accountId) {
      setNotice({ kind: 'error', text: 'Rapor için bir hesap seçin.' })
    return
    }
    try {
      const range = { from, to }
      // Genel ozet ve donemsel raporlar yalnizca yoneticiye aciktir.
      const [s, p, m, t] = await Promise.all([
        manager ? get<Summary>('/api/reports/summary' + qs(range)) : Promise.resolve(null),
        manager ? get<PeriodReport>('/api/reports/periodic' + qs({ period, ...range })) : Promise.resolve(null),
        accountId ? get<AccountMovement>(`/api/reports/accounts/${accountId}` + qs(range)) : Promise.resolve(null),
        accountId
          ? get<Page<Transaction>>(`/api/accounts/${accountId}/transactions` + qs({ ...range, size: 200, sort: 'createdAt,desc' }))
          : Promise.resolve(null),
      ])
      setSummary(s)
      setPeriodic(p)
      setMovement(m)
      setTxs(t)
      setApplied({ from, to, period, accountId })
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }

  return (
    <>
      <section className="card">
        <h2>Raporlar</h2>
        <div className="grid">
          <label>Başlangıç<input type="date" value={from} onChange={(e) => setFrom(e.target.value)} /></label>
          <label>Bitiş<input type="date" value={to} onChange={(e) => setTo(e.target.value)} /></label>
          {manager && <label>Dönem
            <select value={period} onChange={(e) => setPeriod(e.target.value)}>
              <option value="DAILY">Günlük</option>
              <option value="WEEKLY">Haftalık</option>
              <option value="MONTHLY">Aylık</option>
            </select>
          </label>}
          <label>{manager ? 'Hesap hareketi (isteğe bağlı)' : 'Hesap'}
            <select value={accountId} onChange={(e) => setAccountId(e.target.value)}>
              <option value="">{manager ? '— seçilmedi —' : 'Hesap seçin'}</option>
              {dir.accounts.map((a) => <option key={a.id} value={a.id}>#{a.id} · {a.accountNumber} · {a.owner}</option>)}
            </select>
          </label>
          <div className="actions"><button onClick={run}>Raporları getir</button></div>
        </div>
                
        <NoticeBox notice={notice} />
        <p className="muted">Tutarlar yalnızca başarılı (SUCCESS) işlemleri kapsar. Tarihler UTC'ye göredir.</p>
      </section>

      {summary && (
        <section className="card">
          <h2>Genel özet</h2>
          <div className="stats">
            <Stat label="Toplam giriş" value={money(summary.totalInflow)} />
            <Stat label="Toplam çıkış" value={money(summary.totalOutflow)} />
            <Stat label="Net akış" value={money(summary.netFlow)} />
            <Stat label="Transfer hacmi" value={money(summary.totalTransferVolume)} />
            <Stat label="Başarılı" value={String(summary.successCount)} />
            <Stat label="Başarısız" value={String(summary.failedCount)} />
            <Stat label="Bekleyen" value={String(summary.pendingCount)} />
          </div>
        </section>
      )}

      {periodic && (
        <section className="card">
          <h2>Dönemsel rapor</h2>
          <table>
            <thead><tr><th>Dönem başı</th><th>Giriş</th><th>Çıkış</th><th>Transfer</th><th>Başarılı</th><th>Başarısız</th><th>Bekleyen</th></tr></thead>
            <tbody>
              {periodic.entries.map((e) => (
                <tr key={e.periodStart}>
                  <td>{e.periodStart}</td><td className="num">{money(e.totalInflow)}</td><td className="num">{money(e.totalOutflow)}</td>
                  <td className="num">{money(e.totalTransferVolume)}</td><td>{e.successCount}</td><td>{e.failedCount}</td><td>{e.pendingCount}</td>
                </tr>
              ))}
              {periodic.entries.length === 0 && <tr><td colSpan={7} className="muted">Bu aralıkta işlem yok.</td></tr>}
            </tbody>
          </table>
        </section>
      )}

      {movement && (
        <section className="card">
          <h2>Hesap hareketi · {movement.accountNumber}</h2>
          <div className="stats">
            <Stat label="Güncel bakiye" value={money(movement.currentBalance)} />
            <Stat label="Toplam alacak" value={money(movement.totalCredited)} />
            <Stat label="Toplam borç" value={money(movement.totalDebited)} />
            <Stat label="Net hareket" value={money(movement.netMovement)} />
            <Stat label="Başarılı" value={String(movement.successCount)} />
            <Stat label="Başarısız" value={String(movement.failedCount)} />
          </div>
          <table>
            <thead><tr><th>İşlem no</th><th>Tarih</th><th>Tür</th><th>Yön</th><th>Durum</th><th>Tutar</th></tr></thead>
            <tbody>
              {txs?.content.map((t) => (
                <tr key={t.id}>
                  <td>{t.reference}</td>
                  <td>{dateTime(t.createdAt)}</td>
                  <td>{t.type}</td>
                  <td>{t.sourceAccountId === movement.accountId ? 'Çıkış' : 'Giriş'}</td>
                  <td>{t.status}</td>
                  <td className="num">{money(t.amount)}</td>
                </tr>
              ))}
              {txs && txs.content.length === 0 && <tr><td colSpan={6} className="muted">Bu aralıkta işlem yok.</td></tr>}
            </tbody>
          </table>
        </section>
      )}

      {applied && <ExportMenu busy={busy} onPick={exportReport} />}
    </>
  )
}


function Stat({ label, value }: { label: string; value: string }) {
  return <div className="stat"><div className="stat-label">{label}</div><div className="stat-value">{value}</div></div>
}
function ExportMenu({ busy, onPick }: { busy: boolean; onPick: (f: 'xlsx' | 'csv') => void }) {
  const [open, setOpen] = useState(false)
  return (
    <div className="export-fab">
      {open && (
        <div className="export-menu">
          <button type="button" onClick={() => { setOpen(false); onPick('xlsx') }}>Excel (.xlsx)</button>
          <button type="button" onClick={() => { setOpen(false); onPick('csv') }}>CSV (.csv)</button>
        </div>
      )}
      <button type="button" className="export-main" disabled={busy} onClick={() => setOpen((o) => !o)}>
        {busy ? 'Hazırlanıyor…' : 'Raporu indir ▴'}
      </button>
    </div>
  )
}