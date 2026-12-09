export type AccountStatus = 'ACTIVE' | 'INACTIVE'
export type TransactionType = 'DEPOSIT' | 'WITHDRAWAL' | 'TRANSFER' | 'REVERSAL'
export type TransactionStatus = 'PENDING' | 'SUCCESS' | 'FAILED'

// Tutarlar JSON'da sayi olarak gelir (BigDecimal -> number); gosterimde 2 haneye sabitlenir.
export interface Customer {
  id: number
  firstName: string
  lastName: string
  email: string
  phone: string | null
  createdAt: string
  updatedAt: string
}

export interface Account {
  id: number
  accountNumber: string
  customerId: number
  balance: number
  status: AccountStatus
  createdAt: string
}

export interface Transaction {
  id: number
  reference: string
  type: TransactionType
  status: TransactionStatus
  amount: number
  sourceAccountId: number | null
  targetAccountId: number | null
  sourceBalanceAfter: number | null
  targetBalanceAfter: number | null
  reversalOfId: number | null
  idempotencyKey: string | null
  description: string | null
  failureCode: string | null
  failureReason: string | null
  createdAt: string
  completedAt: string | null
}

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  first: boolean
  last: boolean
}

export interface Summary {
  from: string | null
  to: string | null
  totalInflow: number
  totalOutflow: number
  netFlow: number
  totalTransferVolume: number
  successCount: number
  failedCount: number
  pendingCount: number
}

export interface PeriodEntry {
  periodStart: string
  totalInflow: number
  totalOutflow: number
  totalTransferVolume: number
  successCount: number
  failedCount: number
  pendingCount: number
}

export interface PeriodReport {
  period: string
  from: string | null
  to: string | null
  entries: PeriodEntry[]
}

export interface AccountMovement {
  accountId: number
  accountNumber: string
  currentBalance: number
  from: string | null
  to: string | null
  totalCredited: number
  totalDebited: number
  netMovement: number
  successCount: number
  failedCount: number
  breakdown: { type: TransactionType; direction: string; status: TransactionStatus; count: number; totalAmount: number }[]
}

export interface ApiErrorBody {
  status: number
  code: string
  message: string
  fieldErrors?: { field: string; message: string }[] | null
}

export interface BalanceLike {
  accountId: number
  accountNumber: string
  balance: number
  status: AccountStatus
  queriedAt: string
}

export type Role = 'MANAGER' | 'CUSTOMER'

export interface LoginResponse {
  token: string
  tokenType: string
  expiresAt: string
  email: string
  role: Role
  customerId: number | null
}

export interface AccountLookup {
  id: number
  accountNumber: string
  ownerName: string
  status: AccountStatus
}
