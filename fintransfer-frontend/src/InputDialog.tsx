import { useEffect, useState, type FormEvent } from 'react'

/** window.prompt yerine uygulamanin kendi popup'i. Deger onaylaninca onSubmit cagrilir; kapatmayi cagiran taraf yapar. */
export default function InputDialog({
  title,
  description,
  label,
  type = 'text',
  minLength = 0,
  confirmText = 'Tamam',
  onSubmit,
  onCancel,
}: {
  title: string
  description?: string
  label: string
  type?: 'text' | 'password'
  minLength?: number
  confirmText?: string
  onSubmit: (value: string) => void
  onCancel: () => void
}) {
  const [value, setValue] = useState('')
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onCancel()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [onCancel])

  function submit(e: FormEvent) {
    e.preventDefault()
    if (value.length < minLength) {
      setError(`En az ${minLength} karakter girin.`)
      return
    }
    onSubmit(value)
  }

  return (
    <div className="modal-backdrop" onClick={onCancel}>
      <form className="modal" onClick={(e) => e.stopPropagation()} onSubmit={submit}>
        <h3>{title}</h3>
        {description && <p className="muted">{description}</p>}
        <label>
          {label}
          <input
            type={type}
            value={value}
            onChange={(e) => { setValue(e.target.value); setError(null) }}
            autoComplete={type === 'password' ? 'new-password' : 'off'}
            autoFocus
          />
        </label>
        {error && <div className="notice error" style={{ marginTop: 12 }}>{error}</div>}
        <div className="modal-actions">
          <button type="button" className="secondary" onClick={onCancel}>Vazgeç</button>
          <button type="submit">{confirmText}</button>
        </div>
      </form>
    </div>
  )
}