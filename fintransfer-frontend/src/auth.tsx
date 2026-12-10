import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { post, setToken, setUnauthorizedHandler } from './api'
import type { LoginResponse, Role } from './types'

export interface Session {
  token: string
  email: string
  role: Role
  customerId: number | null
  expiresAt: string
}

interface AuthValue {
  session: Session | null
  login: (email: string, password: string, expectedRole?: Role) => Promise<void>
  logout: () => void
  expired: boolean
}

const KEY = 'fintransfer.session'
const Ctx = createContext<AuthValue | null>(null)

// sessionStorage: sekme kapaninca oturum biter. Bellekteki token sayfa yenilenince kaybolacagi icin burada da tutulur.
function load(): Session | null {
  try {
    const raw = sessionStorage.getItem(KEY)
    if (!raw) return null
    const s = JSON.parse(raw) as Session
    return new Date(s.expiresAt).getTime() > Date.now() ? s : null
  } catch {
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(() => {
    const s = load()
    setToken(s?.token ?? null)
    return s
  })
  const [expired, setExpired] = useState(false)

  const logout = useCallback(() => {
    setToken(null)
    setSession(null)
    try {
      sessionStorage.removeItem(KEY)
    } catch {
      /* depolama kapali olabilir */
    }
  }, [])

  useEffect(() => {
    setUnauthorizedHandler(() => {
      logout()
      setExpired(true)
    })
    return () => setUnauthorizedHandler(null)
  }, [logout])

  const login = useCallback(async (email: string, password: string, expectedRole?: Role) => {
    const r = await post<LoginResponse>('/api/auth/login', { email, password })
    // Sifre dogru ama hesap secilen sekmeye ait degilse oturum acilmaz (yalnizca arayuz ayrimi; yetkiyi backend belirler).
    if (expectedRole && r.data.role !== expectedRole) {
      throw new Error(
        expectedRole === 'MANAGER'
          ? 'Bu bir müşteri hesabı. Lütfen "Müşteri" sekmesinden giriş yapın.'
          : 'Bu bir hesap yöneticisi hesabı. Lütfen "Hesap yöneticisi" sekmesinden giriş yapın.',
      )
    }
    const s: Session = {
      token: r.data.token,
      email: r.data.email,
      role: r.data.role,
      customerId: r.data.customerId,
      expiresAt: r.data.expiresAt,
    }
    setToken(s.token)
    setSession(s)
    setExpired(false)
    try {
      sessionStorage.setItem(KEY, JSON.stringify(s))
    } catch {
      /* depolama kapali olabilir */
    }
  }, [])

  const value = useMemo(() => ({ session, login, logout, expired }), [session, login, logout, expired])
  return <Ctx.Provider value={value}>{children}</Ctx.Provider>
}

export function useAuth(): AuthValue {
  const v = useContext(Ctx)
  if (!v) throw new Error('AuthProvider eksik')
  return v
}
