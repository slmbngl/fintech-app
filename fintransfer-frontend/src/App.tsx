import { BrowserRouter, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom'
import { AuthProvider, useAuth, type Session } from './auth'
import { useDirectory } from './util'
import Login from './pages/Login'
import Customers from './pages/Customers'
import Accounts from './pages/Accounts'
import Operations from './pages/Operations'
import History from './pages/History'
import Reports from './pages/Reports'
import MyAccounts from './pages/MyAccounts'
import ForgotPassword from './pages/ForgotPassword'
import ResetPassword from './pages/ResetPassword'
export default function App() {
  return (
    <BrowserRouter>
      <AuthProvider>
        <Shell />
      </AuthProvider>
    </BrowserRouter>
  )
}

function Shell() {
  const { session, expired } = useAuth()
  const location = useLocation()
  if (!session) {
    // Oturum suresi dolduysa giris sonrasi kaldigi sayfaya donulur; bilincli cikista donulmez.
    return (
      <Routes>
        <Route path="/login" element={<Login />} />
        <Route path="*" element={<Navigate to="/login" replace state={expired ? { from: location.pathname } : undefined} />} />
        <Route path="/forgot-password" element={<ForgotPassword />} />
        <Route path="/reset-password" element={<ResetPassword />} />
      </Routes>
    )
  }
  return <Workspace session={session} />
}

const MANAGER_NAV = [
  { to: '/customers', label: 'Müşteriler' },
  { to: '/accounts', label: 'Hesaplar' },
  { to: '/history', label: 'Geçmiş' },
  { to: '/reports', label: 'Raporlar' },
]
const CUSTOMER_NAV = [
  { to: '/my-accounts', label: 'Hesaplarım' },
  { to: '/operations', label: 'İşlemler' },
  { to: '/history', label: 'Geçmiş' },
  { to: '/reports', label: 'Raporlar' },
]

// Her rol icin ayri arayuz ve ayri adresler. Not: bu yalnizca kullanim kolayligidir; yetkiyi backend uygular.
function Workspace({ session }: { session: Session }) {
  const { logout } = useAuth()
  const location = useLocation()
  const manager = session.role === 'MANAGER'
  const nav = manager ? MANAGER_NAV : CUSTOMER_NAV
  const home = nav[0].to
  const from = (location.state as { from?: string } | null)?.from
  const dir = useDirectory(session)

  return (
    <div className="app">
      <header>
        <h1>FinTransfer</h1>
        <span className={`role ${manager ? 'role-manager' : 'role-customer'}`}>
          {manager ? 'Hesap yöneticisi' : 'Müşteri'}
        </span>
        <nav>
          {nav.map((n) => (
            <NavLink key={n.to} to={n.to} className={({ isActive }) => (isActive ? 'active' : '')}>{n.label}</NavLink>
          ))}
        </nav>
        <div className="who">
          <span className="muted">{session.email}</span>
          <button className="secondary" onClick={logout}>Çıkış</button>
        </div>
      </header>
      {dir.error && <div className="notice error">Veriler yüklenemedi: {dir.error}</div>}
      <main>
        <Routes>
          {manager ? (
            <>
              <Route path="/customers" element={<Customers dir={dir} />} />
              <Route path="/accounts" element={<Accounts dir={dir} />} />
            </>
          ) : (
            <>
              <Route path="/my-accounts" element={<MyAccounts dir={dir} />} />
              <Route path="/operations" element={<Operations dir={dir} />} />
            </>
          )}
          <Route path="/history" element={<History dir={dir} manager={manager} />} />
          <Route path="/reports" element={<Reports dir={dir} manager={manager} />} />
          <Route path="/login" element={<Navigate to={from ?? home} replace />} />
          {/* "/" ve rolun erisemedigi adresler ana sayfaya doner */}
          <Route path="*" element={<Navigate to={home} replace />} />
        </Routes>
      </main>
    </div>
  )
}