import { useEffect, useState, type FormEvent } from 'react'
import { post } from './api'
import { useAuth } from './auth'
import { errorText } from './util'

/** Oturumdaki kullanicinin sifresini yeniden ister. Dogrulama icin mevcut login ucu kullanilir; donen token atilir. */
export default function PasswordDialog({
  title,
  onConfirmed,
  onCancel,
}: {
  title: string
  onConfirmed: () => void
  onCancel: () => void
}) {
  const { session } = useAuth()
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onCancel()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onCancel])

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!session) return
    setBusy(true)
    setError(null)
    try {
      await post('/api/auth/login', { email: session.email, password })
      onConfirmed()
    } catch (err) {
      setError(errorText(err))
      setBusy(false)
    }
  }

  return (
    <div className="modal-backdrop" onClick={onCancel}>
      <form className="modal" onClick={(e) => e.stopPropagation()} onSubmit={submit}>
        <h3>{title}</h3>
        <p className="muted">Devam etmek için şifrenizi girin.</p>
        <input
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          placeholder="Şifre"
          autoFocus
          required
        />
        {error && <div className="notice error" style={{ marginTop: 12 }}>{error}</div>}
        <div className="modal-actions">
          <button type="button" className="secondary" onClick={onCancel}>Vazgeç</button>
          <button type="submit" disabled={busy}>{busy ? 'Doğrulanıyor…' : 'Göster'}</button>
        </div>
      </form>
    </div>
  )
}