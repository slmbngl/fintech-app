import { useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { post } from '../api'
import { errorText } from '../util'

export default function ForgotPassword() {
  const [email, setEmail] = useState('')
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await post('/api/auth/forgot-password', { email: email.trim() })
      setSent(true)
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
        <h2 style={{ marginTop: 12 }}>Şifremi unuttum</h2>
        {sent ? (
          <>
            <div className="notice ok">
              Bu e-posta adresiyle kayıtlı bir hesap varsa şifre yenileme bağlantısı gönderildi. Bağlantı 30 dakika geçerlidir.
            </div>
            <p className="muted">Gelen kutunuzu kontrol edin. Bağlantı gelmediyse e-posta adresini kontrol edip tekrar deneyebilirsiniz.</p>
          </>
        ) : (
          <>
            <p className="muted">Hesabınızın e-posta adresini girin, size şifre yenileme bağlantısı gönderelim.</p>
            <form onSubmit={submit} className="stack">
              <label>E-posta<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus required /></label>
              <button type="submit" disabled={busy}>{busy ? 'Gönderiliyor…' : 'Bağlantı gönder'}</button>
            </form>
            {error && <div className="notice error">{error}</div>}
          </>
        )}
        <p className="auth-links"><Link to="/login">← Girişe dön</Link></p>
      </section>
    </div>
  )
}