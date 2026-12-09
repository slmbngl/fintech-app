import { useState } from 'react'
import { AuthProvider, useAuth, type Session } from './auth'
import { useDirectory } from './util'
import Login from './pages/Login'
import Customers from './pages/Customers'
import Accounts from './pages/Accounts'
import Operations from './pages/Operations'
import History from './pages/History'
import Reports from './pages/Reports'
import MyAccounts from './pages/MyAccounts'

export default function App() {
  return (
    <AuthProvider>
      <Shell />
    </AuthProvider>
  )
}

function Shell() {
  const { session } = useAuth()
  return session ? <Workspace session={session} /> : <Login />
}

const MANAGER_TABS = ['Müşteriler', 'Hesaplar', 'Geçmiş', 'Raporlar'] as const
const CUSTOMER_TABS = ['Hesaplarım', 'İşlemler', 'Geçmiş', 'Raporlar'] as const

// Her rol icin ayri arayuz. Not: bu yalnizca kullanim kolayligidir; yetkiyi backend uygular.
function Workspace({ session }: { session: Session }) {
  const { logout } = useAuth()
  const manager = session.role === 'MANAGER'
  const tabs: readonly string[] = manager ? MANAGER_TABS : CUSTOMER_TABS
  const [tab, setTab] = useState<string>(tabs[0])
  const dir = useDirectory(session)

  return (
    <div className="app">
      <header>
        <h1>FinTransfer</h1>
        <span className={`role ${manager ? 'role-manager' : 'role-customer'}`}>
          {manager ? 'Hesap yöneticisi' : 'Müşteri'}
        </span>
        <nav>
          {tabs.map((t) => (
            <button key={t} className={t === tab ? 'active' : ''} onClick={() => setTab(t)}>{t}</button>
          ))}
        </nav>
        <div className="who">
          <span className="muted">{session.email}</span>
          <button className="secondary" onClick={logout}>Çıkış</button>
        </div>
      </header>
      {dir.error && <div className="notice error">Veriler yüklenemedi: {dir.error}</div>}
      <main>
        {manager && tab === 'Müşteriler' && <Customers dir={dir} />}
        {manager && tab === 'Hesaplar' && <Accounts dir={dir} />}
        {!manager && tab === 'Hesaplarım' && <MyAccounts dir={dir} />}
        {!manager && tab === 'İşlemler' && <Operations dir={dir} />}
        {tab === 'Geçmiş' && <History dir={dir} manager={manager} />}
        {tab === 'Raporlar' && <Reports dir={dir} manager={manager} />}
      </main>
    </div>
  )
}
