import { useState } from 'react'
import { useDirectory } from './util'
import Customers from './pages/Customers'
import Accounts from './pages/Accounts'
import Operations from './pages/Operations'
import History from './pages/History'
import Reports from './pages/Reports'

const TABS = ['Müşteriler', 'Hesaplar', 'İşlemler', 'Geçmiş', 'Raporlar'] as const
type Tab = (typeof TABS)[number]

export default function App() {
  const [tab, setTab] = useState<Tab>('Müşteriler')
  const dir = useDirectory()

  return (
    <div className="app">
      <header>
        <h1>FinTransfer</h1>
        <nav>
          {TABS.map((t) => (
            <button key={t} className={t === tab ? 'active' : ''} onClick={() => setTab(t)}>
              {t}
            </button>
          ))}
        </nav>
      </header>
      {dir.error && <div className="notice error">Veriler yüklenemedi: {dir.error}</div>}
      <main>
        {tab === 'Müşteriler' && <Customers dir={dir} />}
        {tab === 'Hesaplar' && <Accounts dir={dir} />}
        {tab === 'İşlemler' && <Operations dir={dir} />}
        {tab === 'Geçmiş' && <History dir={dir} />}
        {tab === 'Raporlar' && <Reports dir={dir} />}
      </main>
    </div>
  )
}
