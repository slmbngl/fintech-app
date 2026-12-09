import { useState, type FormEvent } from 'react'
import { ApiError, get, post } from '../api'
import type { AccountLookup, Transaction } from '../types'
import { AccountSelect, Badge, errorText, money, newKey, NoticeBox, type Directory, type Notice } from '../util'

type Mode = 'deposit' | 'withdraw' | 'transfer'
type Recipient = 'own' | 'other'
const TITLES: Record<Mode, string> = { deposit: 'Para yatır', withdraw: 'Para çek', transfer: 'Transfer' }

/** Musteri islemleri: yalnizca kendi hesaplarindan. Baska bir musteriye transferde alici hesap numarasiyla dogrulanir. */
export default function Operations({ dir }: { dir: Directory }) {
  const [mode, setMode] = useState<Mode>('transfer')
  const [source, setSource] = useState('')
  const [recipient, setRecipient] = useState<Recipient>('own')
  const [ownTarget, setOwnTarget] = useState('')
  const [number, setNumber] = useState('')
  const [found, setFound] = useState<AccountLookup | null>(null)
  const [amount, setAmount] = useState('')
  const [description, setDescription] = useState('')
  const [notice, setNotice] = useState<Notice>(null)
  const [last, setLast] = useState<Transaction | null>(null)
  const [busy, setBusy] = useState(false)
  // Idempotency-Key: ayni form gonderimi tekrarlanirsa (cift tiklama, ag hatasi) ayni anahtar gider
  // ve backend parayi ikinci kez hareket ettirmez. Kesin sonuc (basari / is kurali reddi) gelince yenilenir.
  const [key, setKey] = useState(newKey())

  async function lookup() {
    setFound(null)
    setNotice(null)
    try {
      setFound(await get<AccountLookup>(`/api/accounts/lookup/${encodeURIComponent(number.trim())}`))
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }

  const targetId = recipient === 'own' ? ownTarget : found ? String(found.id) : ''

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (busy) return
    if (mode === 'transfer' && !targetId) {
      setNotice({ kind: 'error', text: recipient === 'own' ? 'Alıcı hesabı seçin.' : 'Önce alıcı hesap numarasını doğrulayın.' })
      return
    }
    setBusy(true)
    setNotice(null)
    const desc = description.trim() === '' ? null : description
    try {
      let r
      if (mode === 'transfer') {
        r = await post<Transaction>('/api/transactions/transfer',
          { sourceAccountId: Number(source), targetAccountId: Number(targetId), amount, description: desc }, key)
      } else {
        r = await post<Transaction>(`/api/transactions/${mode}`, { accountId: Number(source), amount, description: desc }, key)
      }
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

  const otherOwn = dir.accounts.filter((a) => String(a.id) !== source)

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
        <label>{mode === 'transfer' ? 'Gönderen hesabım' : 'Hesabım'}
          <AccountSelect value={source} onChange={setSource} accounts={dir.accounts} />
        </label>

        {mode === 'transfer' && (
          <>
            <label>Alıcı
              <select value={recipient} onChange={(e) => { setRecipient(e.target.value as Recipient); setNotice(null) }}>
                <option value="own">Kendi hesaplarım arası</option>
                <option value="other">Başka bir müşteri (hesap numarası ile)</option>
              </select>
            </label>
            {recipient === 'own' ? (
              <label>Alıcı hesabım
                <AccountSelect value={ownTarget} onChange={setOwnTarget} accounts={otherOwn} placeholder="Alıcı hesap seçin" />
              </label>
            ) : (
              <label>Alıcı hesap numarası
                <div className="row">
                  <input value={number} onChange={(e) => { setNumber(e.target.value); setFound(null) }} placeholder="1000000002" />
                  <button type="button" className="secondary" onClick={lookup} disabled={!number.trim()}>Doğrula</button>
                </div>
              </label>
            )}
          </>
        )}

        {mode === 'transfer' && recipient === 'other' && found && (
          <div className="notice ok wide">
            Alıcı: {found.ownerName} · {found.accountNumber}
            {found.status === 'INACTIVE' ? ' (pasif hesap: işlem reddedilir)' : ''}
          </div>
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
              {last.sourceBalanceAfter !== null && <tr><th>İşlem sonrası bakiye (gönderen hesap)</th><td>{money(last.sourceBalanceAfter)}</td></tr>}
              {last.targetBalanceAfter !== null && <tr><th>İşlem sonrası bakiye (alıcı hesap)</th><td>{money(last.targetBalanceAfter)}</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
