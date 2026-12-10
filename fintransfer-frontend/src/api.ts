import type { ApiErrorBody } from './types'

export class ApiError extends Error {
  status: number
  code: string
  fieldErrors: { field: string; message: string }[]
  /** true: istek sunucuya ulasti ve is kurali/dogrulama sonucu reddedildi (ayni anahtarla tekrar denemek anlamsiz) */
  definitive: boolean

  constructor(status: number, body?: Partial<ApiErrorBody>) {
    const fields = body?.fieldErrors ?? []
    const detail = fields.length ? ' (' + fields.map((f) => `${f.field}: ${f.message}`).join(', ') + ')' : ''
    super((body?.message ?? 'Beklenmeyen hata') + detail)
    this.status = status
    this.code = body?.code ?? 'UNKNOWN'
    this.fieldErrors = fields
    this.definitive = status > 0 && status < 500
  }
}

export interface ApiResult<T> {
  data: T
  status: number
  replayed: boolean
}

let token: string | null = null
let onUnauthorized: (() => void) | null = null

export function setToken(value: string | null) {
  token = value
}

/** Cagrilir: token suresi dolmus / gecersiz (login istegi haric). */
export function setUnauthorizedHandler(handler: (() => void) | null) {
  onUnauthorized = handler
}

async function call<T>(method: string, url: string, body?: unknown, headers: Record<string, string> = {}): Promise<ApiResult<T>> {
  let res: Response
  try {
    res = await fetch(url, {
      method,
      headers: {
        ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...headers,
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new ApiError(0, { code: 'NETWORK', message: 'Sunucuya ulasilamadi. Backend calisiyor mu? (http://localhost:8080)' })
  }
  const text = await res.text()
  const json = text ? JSON.parse(text) : undefined
  if (res.status === 401 && token && !url.endsWith('/api/auth/login')) onUnauthorized?.()
  if (!res.ok) throw new ApiError(res.status, json)
  return { data: json as T, status: res.status, replayed: res.headers.get('Idempotent-Replayed') === 'true' }
}

export const get = <T>(url: string) => call<T>('GET', url).then((r) => r.data)
export const post = <T>(url: string, body?: unknown, idempotencyKey?: string) =>
  call<T>('POST', url, body ?? {}, idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : {})
export const put = <T>(url: string, body: unknown) => call<T>('PUT', url, body).then((r) => r.data)
export const patch = <T>(url: string, body: unknown) => call<T>('PATCH', url, body).then((r) => r.data)

/** Bos / undefined degerleri atarak query string uretir. */
export function qs(params: Record<string, string | number | undefined | null>): string {
  const p = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) if (v !== undefined && v !== null && v !== '') p.set(k, String(v))
  const s = p.toString()
  return s ? `?${s}` : ''
}
export async function download(url: string, fallbackName: string) {
  let res: Response
  try {
    res = await fetch(url, { headers: token ? { Authorization: `Bearer ${token}` } : {} })
  } catch {
    throw new ApiError(0, { code: 'NETWORK', message: 'Sunucuya ulasilamadi. Backend calisiyor mu?' })
  }
  if (res.status === 401 && token) onUnauthorized?.()
  if (!res.ok) {
    const text = await res.text()
    throw new ApiError(res.status, text ? JSON.parse(text) : undefined)
  }
  const blob = await res.blob()
  const name = /filename="?([^";]+)"?/.exec(res.headers.get('Content-Disposition') ?? '')?.[1] ?? fallbackName
  const href = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = href
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(href)
}