import { useState, type FormEvent } from 'react'
import { useAuth } from '../auth'
import type { Role } from '../types'
import { errorText } from '../util'
import { Link } from 'react-router-dom'

const ROLES: { role: Role; label: string; title: string; hint: string }[] = [
  { role: 'CUSTOMER', label: 'Müşteri', title: 'Müşteri girişi', hint: 'Hesaplarınızı görüntüleyin, para transferi yapın.' },
  { role: 'MANAGER', label: 'Hesap yöneticisi', title: 'Yönetici girişi', hint: 'Müşterileri, hesapları ve raporları yönetin.' },
]

export default function Login() {
  const { login, expired } = useAuth()
  const [role, setRole] = useState<Role>('CUSTOMER')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const current = ROLES.find((r) => r.role === role)!

  function pick(next: Role) {
    setRole(next)
    setError(null)
  }

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await login(email.trim(), password, role)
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
        <div className="segmented" role="tablist">
          {ROLES.map((r) => (
            <button
              key={r.role}
              type="button"
              role="tab"
              aria-selected={r.role === role}
              className={r.role === role ? 'active' : ''}
              onClick={() => pick(r.role)}
            >
              {r.label}
            </button>
          ))}
        </div>
        <h2 style={{ marginTop: 12 }}>{current.title}</h2>
        <p className="muted">{current.hint}</p>
        {expired && <div className="notice info">Oturum süreniz doldu, lütfen yeniden giriş yapın.</div>}
        <form onSubmit={submit} className="stack">
          <label>E-posta<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus required /></label>
          <label>Şifre<input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required /></label>
          <button type="submit" disabled={busy}>{busy ? 'Giriş yapılıyor…' : 'Giriş yap'}</button>
        </form>
        {role === 'MANAGER' && (
          <p className="muted" >
            Demo hesabı: <span>manager@fintransfer.local</span> <br/> Şifre: <span>Manager123!</span>
          </p>
        )}
        {error && <div className="notice error">{error}</div>}
        <p className="auth-links"><Link to="/forgot-password">Şifremi unuttum</Link></p>
      </section>
    </div>
  )
}