import { useState, type FormEvent } from 'react'
import { post, put } from '../api'
import type { Customer } from '../types'
import { dateTime, errorText, NoticeBox, type Directory, type Notice } from '../util'
import InputDialog from '../InputDialog'

const empty = { firstName: '', lastName: '', email: '', phone: '', password: '' }

export default function Customers({ dir }: { dir: Directory }) {
  const [form, setForm] = useState(empty)
  const [editId, setEditId] = useState<number | null>(null)
  const [notice, setNotice] = useState<Notice>(null)
  const [pwTarget, setPwTarget] = useState<Customer | null>(null)
  const set = (k: keyof typeof empty) => (e: React.ChangeEvent<HTMLInputElement>) => setForm({ ...form, [k]: e.target.value })

  async function submit(e: FormEvent) {
    e.preventDefault()
    const { password, ...profile } = form
    const body = { ...profile, phone: form.phone.trim() === '' ? null : form.phone }
    try {
      if (editId === null) {
        const r = await post<Customer>('/api/customers', { ...body, password })
        setNotice({ kind: 'ok', text: `Müşteri oluşturuldu (#${r.data.id}). Hesap açmak için "Hesaplar" sekmesine geçin.` })
      } else {
        await put<Customer>(`/api/customers/${editId}`, body)
        setNotice({ kind: 'ok', text: `Müşteri #${editId} güncellendi.` })
      }
      setForm(empty)
      setEditId(null)
      await dir.reload()
    } catch (err) {
      setNotice({ kind: 'error', text: errorText(err) })
    }
  }

   async function applyPassword(c: Customer, password: string) {
    setPwTarget(null)
    try {
      await put<void>(`/api/customers/${c.id}/password`, { password })
      setNotice({ kind: 'ok', text: `Müşteri #${c.id} için şifre ayarlandı.` })
    } catch (err) {
      setNotice({ kind: 'error', text: errorText(err) })
    }
  }

  function edit(c: Customer) {
    setEditId(c.id)
    setForm({ firstName: c.firstName, lastName: c.lastName, email: c.email, phone: c.phone ?? '', password: '' })
    setNotice(null)
  }

  return (
    <>
      <section className="card">
        <h2>{editId === null ? 'Yeni müşteri' : `Müşteri #${editId} düzenle`}</h2>
        <form onSubmit={submit} className="grid">
          <label>Ad<input value={form.firstName} onChange={set('firstName')} required /></label>
          <label>Soyad<input value={form.lastName} onChange={set('lastName')} required /></label>
          <label>E-posta<input type="email" value={form.email} onChange={set('email')} required /></label>
          <label>Telefon<input value={form.phone} onChange={set('phone')} placeholder="+905551112233" /></label>
          {editId === null && (
            <label>Giriş şifresi (en az 8 karakter)
              <input type="password" value={form.password} onChange={set('password')} minLength={8} maxLength={72} required />
            </label>
          )}
          <div className="actions">
            <button type="submit">{editId === null ? 'Oluştur' : 'Kaydet'}</button>
            {editId !== null && (
              <button type="button" className="secondary" onClick={() => { setEditId(null); setForm(empty) }}>
                Vazgeç
              </button>
            )}
          </div>
        </form>
        <NoticeBox notice={notice} />
      </section>

      <section className="card">
        <h2>Müşteriler ({dir.customers.length})</h2>
        <table>
          <thead>
            <tr><th>#</th><th>Ad Soyad</th><th>E-posta</th><th>Telefon</th><th>Oluşturma</th><th></th></tr>
          </thead>
          <tbody>
            {dir.customers.map((c) => (
              <tr key={c.id}>
                <td>{c.id}</td>
                <td>{c.firstName} {c.lastName}</td>
                <td>{c.email}</td>
                <td>{c.phone ?? '—'}</td>
                <td>{dateTime(c.createdAt)}</td>
                <td className="actions">
                  <button className="link" onClick={() => edit(c)}>Düzenle</button>
                  <button className="link" onClick={() => setPwTarget(c)}>Şifre belirle</button>
                </td>
              </tr>
            ))}
            {dir.customers.length === 0 && <tr><td colSpan={6} className="muted">Henüz müşteri yok.</td></tr>}
          </tbody>
        </table>
      </section>
      {pwTarget && (
        <InputDialog
          title="Şifre belirle"
          description={`${pwTarget.firstName} ${pwTarget.lastName} için yeni giriş şifresi.`}
          label="Yeni şifre (en az 8 karakter)"
          type="password"
          minLength={8}
          confirmText="Kaydet"
          onSubmit={(pw) => applyPassword(pwTarget, pw)}
          onCancel={() => setPwTarget(null)}
        />
      )}
    </>
  )
}
