import { useCallback, useEffect, useState } from 'react'
import { ApiError, get } from './api'
import type { Session } from './auth'
import type { Account, Customer, Page } from './types'

export const money = (v: number | null | undefined) =>
  v === null || v === undefined ? '—' : v.toLocaleString('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export const dateTime = (iso: string | null) => (iso ? new Date(iso).toLocaleString('tr-TR') : '—')

export const newKey = () => crypto.randomUUID()

export type Notice = { kind: 'ok' | 'error' | 'info'; text: string } | null

export function errorText(e: unknown): string {
  if (e instanceof ApiError) return `${e.code}: ${e.message}`
  return e instanceof Error ? e.message : String(e)
}

export function NoticeBox({ notice }: { notice: Notice }) {
  if (!notice) return null
  return <div className={`notice ${notice.kind}`}>{notice.text}</div>
}

export function Badge({ value }: { value: string }) {
  return <span className={`badge b-${value.toLowerCase()}`}>{value}</span>
}

export interface AccountOption extends Account {
  owner: string
}

/**
 * Yonetici: tum musteriler ve hesaplari (ilk 100 musteri, demo olcegi icin yeterli).
 * Musteri: yalnizca kendi kaydi ve hesaplari (backend baskasinin verisini zaten vermez).
 */
export function useDirectory(session: Session) {
  const [customers, setCustomers] = useState<Customer[]>([])
  const [accounts, setAccounts] = useState<AccountOption[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const isManager = session.role === 'MANAGER'
  const ownId = session.customerId

  const reload = useCallback(async () => {
    setLoading(true)
    try {
      let list: Customer[]
      if (isManager) {
        list = (await get<Page<Customer>>('/api/customers?size=100&sort=id,desc')).content
      } else {
        list = [await get<Customer>(`/api/customers/${ownId}`)]
      }
      const lists = await Promise.all(list.map((c) => get<Account[]>(`/api/customers/${c.id}/accounts`)))
      const all: AccountOption[] = []
      list.forEach((c, i) => lists[i].forEach((a) => all.push({ ...a, owner: `${c.firstName} ${c.lastName}` })))
      all.sort((a, b) => a.id - b.id)
      setCustomers(list)
      setAccounts(all)
      setError(null)
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }, [isManager, ownId])

  useEffect(() => {
    void reload()
  }, [reload])

  return { customers, accounts, loading, error, reload }
}

export type Directory = ReturnType<typeof useDirectory>

export function AccountSelect({
  value,
  onChange,
  accounts,
  placeholder = 'Hesap seçin',
}: {
  value: string
  onChange: (v: string) => void
  accounts: AccountOption[]
  placeholder?: string
}) {
  return (
    <select value={value} onChange={(e) => onChange(e.target.value)} required>
      <option value="">{placeholder}</option>
      {accounts.map((a) => (
        <option key={a.id} value={a.id}>
          #{a.id} · {a.accountNumber} · {a.owner} · {money(a.balance)} {a.status === 'INACTIVE' ? '(pasif)' : ''}
        </option>
      ))}
    </select>
  )
}
