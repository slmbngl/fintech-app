import { useState, type FormEvent } from 'react'
import { ApiError, post } from '../api'
import type { Transaction } from '../types'
import { AccountSelect, Badge, errorText, money, newKey, NoticeBox, type Directory, type Notice } from '../util'

type Mode = 'deposit' | 'withdraw' | 'transfer'
const TITLES: Record<Mode, string> = { deposit: 'Para yatır', withdraw: 'Para çek', transfer: 'Transfer' }

export default function Operations({ dir }: { dir: Directory }) {
  const [mode, setMode] = useState<Mode>('transfer')
  const [source, setSource] = useState('')
  const [target, setTarget] = useState('')
  const [amount, setAmount] = useState('')
  const [description, setDescription] = useState('')
  const [notice, setNotice] = useState<Notice>(null)
  const [last, setLast] = useState<Transaction | null>(null)
  const [busy, setBusy] = useState(false)
  // Idempotency-Key: ayni form gonderimi tekrarlanirsa (cift tiklama, ag hatasi) ayni anahtar gider
  // ve backend parayi ikinci kez hareket ettirmez. Kesin sonuc (basari / is kurali reddi) gelince yenilenir.
  const [key, setKey] = useState(newKey())

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (busy) return
    setBusy(true)
    setNotice(null)
    const desc = description.trim() === '' ? null : description
    try {
      let r
      if (mode === 'deposit') r = await post<Transaction>('/api/transactions/deposit', { accountId: Number(source), amount, description: desc }, key)
      else if (mode === 'withdraw') r = await post<Transaction>('/api/transactions/withdraw', { accountId: Number(source), amount, description: desc }, key)
      else r = await post<Transaction>('/api/transactions/transfer', { sourceAccountId: Number(source), targetAccountId: Number(target), amount, description: desc }, key)
      setLast(r.data)
      setNotice({
        kind: 'ok',
        text: r.replayed
          ? `Bu istek daha önce işlenmiş; aynı sonuç döndü (tekrar para hareketi yapılmadı). Referans: ${r.data.reference}`
          : `İşlem başarılı. Referans: ${r.data.reference}`,
      })
      setAmount('')
      setDescription('')
      setKey(newKey())
      await dir.reload()
    } catch (err) {
      setNotice({ kind: 'error', text: errorText(err) })
      if (err instanceof ApiError && err.definitive) setKey(newKey())
      if (err instanceof ApiError && err.code === 'INSUFFICIENT_BALANCE') await dir.reload()
    } finally {
      setBusy(false)
    }
  }

  const sourceLabel = mode === 'transfer' ? 'Gönderen hesap' : 'Hesap'
  const targets = dir.accounts.filter((a) => String(a.id) !== source)

  return (
    <section className="card">
      <div className="tabs">
        {(Object.keys(TITLES) as Mode[]).map((m) => (
          <button key={m} className={m === mode ? 'active' : ''} onClick={() => { setMode(m); setNotice(null) }}>
            {TITLES[m]}
          </button>
        ))}
      </div>
      <form onSubmit={submit} className="grid">
        <label>{sourceLabel}<AccountSelect value={source} onChange={setSource} accounts={dir.accounts} /></label>
        {mode === 'transfer' && (
          <label>Alıcı hesap<AccountSelect value={target} onChange={setTarget} accounts={targets} placeholder="Alıcı hesap seçin" /></label>
        )}
        <label>Tutar<input type="number" step="0.01" min="0.01" value={amount} onChange={(e) => setAmount(e.target.value)} placeholder="0.00" required /></label>
        <label>Açıklama<input value={description} onChange={(e) => setDescription(e.target.value)} maxLength={255} /></label>
        <div className="actions"><button type="submit" disabled={busy}>{busy ? 'Gönderiliyor…' : TITLES[mode]}</button></div>
      </form>
      <NoticeBox notice={notice} />
      {last && (
        <div className="result">
          <h3>Son işlem</h3>
          <table>
            <tbody>
              <tr><th>Referans</th><td>{last.reference}</td></tr>
              <tr><th>Tür / Durum</th><td>{last.type} <Badge value={last.status} /></td></tr>
              <tr><th>Tutar</th><td>{money(last.amount)}</td></tr>
              {last.sourceAccountId && <tr><th>Gönderen #{last.sourceAccountId} sonrası bakiye</th><td>{money(last.sourceBalanceAfter)}</td></tr>}
              {last.targetAccountId && <tr><th>Alıcı #{last.targetAccountId} sonrası bakiye</th><td>{money(last.targetBalanceAfter)}</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
