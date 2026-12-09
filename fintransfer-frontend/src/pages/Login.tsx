import { useState, type FormEvent } from 'react'
import { useAuth } from '../auth'
import { errorText } from '../util'

export default function Login() {
  const { login, expired } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await login(email.trim(), password)
    } catch (err) {
      setError(errorText(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <section className="card">
        <h1>FinTransfer</h1>
        <p className="muted">Hesap yöneticileri ve müşteriler aynı ekrandan giriş yapar; rolünüze uygun arayüz açılır.</p>
        {expired && <div className="notice info">Oturum süreniz doldu, lütfen yeniden giriş yapın.</div>}
        <form onSubmit={submit} className="stack">
          <label>E-posta<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus required /></label>
          <label>Şifre<input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required /></label>
          <button type="submit" disabled={busy}>{busy ? 'Giriş yapılıyor…' : 'Giriş yap'}</button>
        </form>
        {error && <div className="notice error">{error}</div>}
      </section>
    </div>
  )
}
