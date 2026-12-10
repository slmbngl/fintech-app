import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { ApiError, post } from '../api'
import { errorText } from '../util'

type Phase = 'checking' | 'invalid' | 'ready' | 'done'

const INVALID_LINK = 'Bu bağlantı geçersiz ya da süresi dolmuş. Yeni bir bağlantı isteyin.'

export default function ResetPassword() {
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''
  const [phase, setPhase] = useState<Phase>(token ? 'checking' : 'invalid')
  const [phoneRequired, setPhoneRequired] = useState(false)
  const [phone, setPhone] = useState('')
  const [password, setPassword] = useState('')
  const [repeat, setRepeat] = useState('')
  const [error, setError] = useState<string | null>(token ? null : INVALID_LINK)
  const [busy, setBusy] = useState(false)

  // Baglanti hala gecerli mi, telefon sorusu gerekli mi?
  useEffect(() => {
    if (!token) return
    let cancelled = false
    post<{ phoneCheckRequired: boolean }>('/api/auth/reset-password/check', { token })
      .then((r) => {
        if (cancelled) return
        setPhoneRequired(r.data.phoneCheckRequired)
        setPhase('ready')
      })
      .catch((err) => {
        if (cancelled) return
        setError(err instanceof ApiError && err.code === 'INVALID_RESET_TOKEN' ? INVALID_LINK : errorText(err))
        setPhase('invalid')
      })
    return () => { cancelled = true }
  }, [token])

  async function submit(e: FormEvent) {
    e.preventDefault()
    setError(null)
    if (phoneRequired && !/^\d{4}$/.test(phone.trim())) return setError('Telefon numaranızın son 4 hanesini girin.')
    if (password.length < 8) return setError('Şifre en az 8 karakter olmalı.')
    if (password !== repeat) return setError('Şifreler aynı değil.')
    setBusy(true)
    try {
      await post('/api/auth/reset-password', {
        token,
        newPassword: password,
        phoneLast4: phoneRequired ? phone.trim() : undefined,
      })
      setPhase('done')
    } catch (err) {
      if (err instanceof ApiError && err.code === 'INVALID_RESET_TOKEN') {
        setError(INVALID_LINK + ' (3 yanlış telefon denemesinde bağlantı iptal edilir.)')
        setPhase('invalid')
      } else if (err instanceof ApiError && err.code === 'PHONE_CHECK_FAILED') {
        setError('Telefon numarasının son 4 hanesi eşleşmedi. 3 yanlış denemede bağlantı iptal edilir.')
      } else {
        setError(errorText(err))
      }
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <section className="card">
        <h1>FinTransfer</h1>
        <h2 style={{ marginTop: 12 }}>Yeni şifre belirle</h2>
        {phase === 'checking' && <p className="muted">Bağlantı kontrol ediliyor…</p>}
        {phase === 'invalid' && <div className="notice error">{error}</div>}
        {phase === 'done' && <div className="notice ok">Şifreniz değiştirildi. Yeni şifrenizle giriş yapabilirsiniz.</div>}
        {phase === 'ready' && (
          <>
            <form onSubmit={submit} className="stack">
              {phoneRequired && (
                <label>Telefon numaranızın son 4 hanesi
                  <input
                    value={phone}
                    onChange={(e) => setPhone(e.target.value.replace(/\D/g, '').slice(0, 4))}
                    inputMode="numeric"
                    maxLength={4}
                    placeholder="0000"
                    autoComplete="off"
                    autoFocus
                    required
                  />
                </label>
              )}
              <label>Yeni şifre (en az 8 karakter)
                <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="new-password" autoFocus={!phoneRequired} required />
              </label>
              <label>Yeni şifre (tekrar)
                <input type="password" value={repeat} onChange={(e) => setRepeat(e.target.value)} autoComplete="new-password" required />
              </label>
              <button type="submit" disabled={busy}>{busy ? 'Kaydediliyor…' : 'Şifreyi değiştir'}</button>
            </form>
            {error && <div className="notice error">{error}</div>}
          </>
        )}
        <p className="auth-links">
          {phase === 'done'
            ? <Link to="/login">Girişe git →</Link>
            : <><Link to="/login">← Girişe dön</Link>{' · '}<Link to="/forgot-password">Yeni bağlantı iste</Link></>}
        </p>
      </section>
    </div>
  )
}