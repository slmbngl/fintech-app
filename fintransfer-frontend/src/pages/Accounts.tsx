import { useState } from 'react'
import { get, patch, post } from '../api'
import type { Account, AccountStatus, BalanceLike } from '../types'
import { Badge, dateTime, errorText, money, NoticeBox, type Directory, type Notice } from '../util'

export default function Accounts({ dir }: { dir: Directory }) {
  const [customerId, setCustomerId] = useState('')
  const [notice, setNotice] = useState<Notice>(null)
  const [balances, setBalances] = useState<Record<number, BalanceLike>>({})

  const shown = dir.accounts.filter((a) => !customerId || String(a.customerId) === customerId)

  async function open() {
    try {
      const r = await post<Account>(`/api/customers/${customerId}/accounts`)
      setNotice({ kind: 'ok', text: `Hesap açıldı: ${r.data.accountNumber} (#${r.data.id})` })
      await dir.reload()
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }

  async function toggle(a: Account) {
    const status: AccountStatus = a.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'
    try {
      await patch<Account>(`/api/accounts/${a.id}/status`, { status })
      setNotice({ kind: 'ok', text: `Hesap #${a.id} ${status === 'ACTIVE' ? 'aktifleştirildi' : 'pasifleştirildi'}.` })
      await dir.reload()
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }

  async function balance(a: Account) {
    try {
      const b = await get<BalanceLike>(`/api/accounts/${a.id}/balance`)
      setBalances({ ...balances, [a.id]: b })
    } catch (e) {
      setNotice({ kind: 'error', text: errorText(e) })
    }
  }

  return (
    <section className="card">
      <h2>Hesaplar</h2>
      <div className="row">
        <select value={customerId} onChange={(e) => setCustomerId(e.target.value)}>
          <option value="">Tüm müşteriler</option>
          {dir.customers.map((c) => (
            <option key={c.id} value={c.id}>#{c.id} · {c.firstName} {c.lastName}</option>
          ))}
        </select>
        <button disabled={!customerId} onClick={open} title={customerId ? '' : 'Önce bir müşteri seçin'}>
          Seçili müşteri için hesap aç
        </button>
      </div>
      <NoticeBox notice={notice} />
      <table>
        <thead>
          <tr><th>#</th><th>Hesap no</th><th>Sahibi</th><th>Bakiye</th><th>Durum</th><th>Açılış</th><th></th></tr>
        </thead>
        <tbody>
          {shown.map((a) => (
            <tr key={a.id}>
              <td>{a.id}</td>
              <td>{a.accountNumber}</td>
              <td>{a.owner}</td>
              <td className="num">{money(balances[a.id]?.balance ?? a.balance)}</td>
              <td><Badge value={a.status} /></td>
              <td>{dateTime(a.createdAt)}</td>
              <td className="actions">
                <button className="link" onClick={() => balance(a)}>Bakiye sorgula</button>
                <button className="link" onClick={() => toggle(a)}>{a.status === 'ACTIVE' ? 'Pasifleştir' : 'Aktifleştir'}</button>
              </td>
            </tr>
          ))}
          {shown.length === 0 && <tr><td colSpan={7} className="muted">Hesap yok.</td></tr>}
        </tbody>
      </table>
    </section>
  )
}
