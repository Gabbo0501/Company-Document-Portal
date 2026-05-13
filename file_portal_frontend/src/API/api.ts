import {
  ApiError,
  User, CreateUserPayload, UserListResponse, UserFilters,
  FileInfo, FileListResponse, FileShare, DownloadResult, FileFilters,
  AiMetadata, AiAnalysisValidateRequest, AiAnalysisReprocessRequest, AiQueryRequest, AiQueryResponse,
  AiInsightsSummary,
  ProcessingEventsPage, PipelineStats, EventFilters, ProcessingEvent, SystemHealthResponse, TokenGovernanceSummary,
} from './types'

const FILE_BASE = `/api/files`
const USER_BASE = `/api/users`
const ADMIN_BASE = `/api/admin`

async function checkResponse<T>(res: Response): Promise<T> {
  if (res.ok) {
    const ct = res.headers.get('content-type') || ''
    if (ct.includes('application/json')) return res.json() as Promise<T>
    return res.text() as unknown as T
  }

  let body: Record<string, unknown> | string | null = null
  try {
    const ct = res.headers.get('content-type') || ''
    if (ct.includes('application/json')) body = await res.json()
    else body = await res.text()
  } catch {
    body = null
  }
  const errorMsg = typeof body === 'object' && body ? String(body.message || body.error || '') : ''
  throw new ApiError(res.status, body, errorMsg || `Request failed with status ${res.status}`)
}

// Helper function to get CSRF token from cookie
function getCsrfToken(): string | null {
  const match = document.cookie.match(/XSRF-TOKEN=([^;]+)/)
  return match ? decodeURIComponent(match[1]) : null
}

async function fetchJson<T>(url: string, opts: RequestInit = {}): Promise<T> {
  const headers = new Headers(opts.headers)
  
  // Add CSRF token for non-GET requests
  const method = (opts.method || 'GET').toUpperCase()
  if (method !== 'GET' && method !== 'HEAD' && method !== 'OPTIONS') {
    const csrfToken = getCsrfToken()
    if (csrfToken) {
      headers.set('X-XSRF-TOKEN', csrfToken)
    }
  }

  const res = await fetch(url, {
    ...opts,
    headers,
    credentials: 'include'
  })
  return checkResponse<T>(res)
}

// Gateway-auth userinfo (token-based)
export async function getUserInfo(): Promise<Record<string, unknown> | null> {
  return fetchJson<Record<string, unknown>>(`/api/auth/userinfo`)
}

// DB-backed current user: returns full user info from the UserDetailService
export async function getMyUser(): Promise<User> {
  return fetchJson<User>(`${USER_BASE}/me`)
}

// Users
export async function listUsers(filters: UserFilters = {}): Promise<UserListResponse> {
  const qs = new URLSearchParams()
  if (filters.page !== undefined) qs.append('page', String(filters.page))
  if (filters.size !== undefined) qs.append('size', String(filters.size))
  if (filters.fullName) qs.append('fullName', filters.fullName)
  if (filters.email) qs.append('email', filters.email)
  if (filters.username) qs.append('username', filters.username)
  if (filters.role) qs.append('role', filters.role)
  if (filters.department) qs.append('department', filters.department)
  if (filters.organization) qs.append('organization', filters.organization)
  if (filters.sort) qs.append('sort', filters.sort)
  
  return fetchJson<UserListResponse>(`${USER_BASE}?${qs.toString()}`)
}

export async function getUserById(id: string): Promise<User> {
  return fetchJson<User>(`${USER_BASE}/${id}`)
}

export async function updateUser(id: string, update: Partial<User> & { password?: string }): Promise<User> {
  return fetchJson<User>(`${USER_BASE}/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(update)
  })
}

export async function deleteUser(id: string): Promise<void> {
  await fetchJson<void>(`${USER_BASE}/${id}`, { method: 'DELETE' })
}

export async function createUser(payload: CreateUserPayload): Promise<User> {
  const body: Record<string, unknown> = { 
    fullName: payload.fullName, 
    email: payload.email,
    username: payload.username,
    password: payload.password
  }
  if (payload.organization !== undefined) body.organization = payload.organization
  if (payload.role !== undefined) body.role = payload.role
  if (payload.department !== undefined) body.department = payload.department
  if (payload.storageQuota !== undefined) body.storageQuota = payload.storageQuota
  if (payload.notes !== undefined) body.notes = payload.notes

  return fetchJson<User>(`${USER_BASE}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  })
}

// Files
function buildQuery(params: Record<string, unknown> | null | undefined): string {
  const q = new URLSearchParams()
  Object.entries(params || {}).forEach(([k, v]) => {
    if (v === undefined || v === null || v === '') return
    q.append(k, String(v))
  })
  return q.toString()
}

export async function listFiles(filters: FileFilters = {}): Promise<FileListResponse> {
  const qs = buildQuery(filters as Record<string, unknown>)
  return fetchJson<FileListResponse>(`${FILE_BASE}${qs ? `?${qs}` : ''}`)
}

// New protected endpoints with server-side filtering
export async function getMyFiles(filters: FileFilters = {}): Promise<FileListResponse> {
  const qs = buildQuery(filters as Record<string, unknown>)
  return fetchJson<FileListResponse>(`${FILE_BASE}/my${qs ? `?${qs}` : ''}`)
}

export async function getAllFiles(filters: FileFilters = {}): Promise<FileListResponse> {
  const qs = buildQuery(filters as Record<string, unknown>)
  return fetchJson<FileListResponse>(`${FILE_BASE}/all${qs ? `?${qs}` : ''}`)
}

export async function getDepartmentFiles(filters: FileFilters = {}): Promise<FileListResponse> {
  const qs = buildQuery(filters as Record<string, unknown>)
  return fetchJson<FileListResponse>(`${FILE_BASE}/department${qs ? `?${qs}` : ''}`)
}

export async function getSharedFiles(filters: FileFilters = {}): Promise<FileListResponse> {
  const qs = buildQuery(filters as Record<string, unknown>)
  return fetchJson<FileListResponse>(`${FILE_BASE}/shared${qs ? `?${qs}` : ''}`)
}

// Deprecated - use getMyFiles instead
export async function fetchMyFiles(ownerId: string, extraFilters: FileFilters = {}): Promise<FileListResponse> {
  if (!ownerId) throw new Error('ownerId is required to fetch personal files')
  return listFiles({ ownerId, ...extraFilters })
}

// Deprecated - use getDepartmentFiles instead
export async function fetchDepartmentFiles(department: string, extraFilters: FileFilters = {}): Promise<FileListResponse> {
  if (!department) throw new Error('department is required to fetch department files')
  return listFiles({ department, ...extraFilters })
}

export async function getFile(id: string): Promise<FileInfo> {
  return fetchJson<FileInfo>(`${FILE_BASE}/${id}`)
}

export async function patchFile(id: string, payload: { filename?: string; metadata?: string }): Promise<FileInfo> {
  return fetchJson<FileInfo>(`${FILE_BASE}/${id}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload)
  })
}

export async function deleteFile(id: string): Promise<void> {
  return fetchJson<void>(`${FILE_BASE}/${id}`, { method: 'DELETE' })
}

export async function downloadFile(id: string): Promise<DownloadResult> {
  const resp = await fetch(`${FILE_BASE}/${id}/download`, { credentials: 'include' })
  // response inspected below

  if (resp.status === 404) throw new Error('Error 404: file not found')
  if (!resp.ok) throw new Error('Error ' + resp.status + ': fail to download file (GET)')

  const contentType = resp.headers.get('content-type') || 'application/octet-stream'
  const cd = resp.headers.get('content-disposition') || ''
  let filename = 'download'

  if (cd) {
    const parts = cd.split(';').map(p => p.trim())
    let starVal: string | null = null
    let simpleVal: string | null = null

    for (const p of parts) {
      if (/^filename\*/i.test(p)) {
        const idx = p.indexOf('=')
        if (idx >= 0) starVal = p.substring(idx + 1).trim()
      } else if (/^filename=/i.test(p)) {
        const idx = p.indexOf('=')
        if (idx >= 0) simpleVal = p.substring(idx + 1).trim()
      }
    }

    if (starVal) {
      let v = starVal.replace(/^"|"$/g, '')
      const starParts = v.split("'")
      const encoded = starParts.length >= 3 ? starParts.slice(2).join("'") : v

      try {
        filename = decodeURIComponent(encoded)
      } catch {
        filename = encoded
      }
    } else if (simpleVal) {
      filename = simpleVal.replace(/^"|"$/g, '')
    }
  }

  if (!filename || filename === 'download') {
    try {
      const metaResp = await fetch(`${FILE_BASE}/${id}`, { credentials: 'include' })
      if (metaResp.ok) {
        const meta = await metaResp.json()
        if (meta && meta.filename) filename = meta.filename
      }
    } catch { /* ignore */ }
  }

  const blob = await resp.blob()
  return { blob, filename, contentType }
}

// Shares
export async function listSharesForFile(fileId: string): Promise<FileShare[]> {
  return fetchJson<FileShare[]>(`${FILE_BASE}/${fileId}/shares`)
}

export async function createShare(fileId: string, userId: string, permission: string = 'READ'): Promise<FileShare> {
  return fetchJson<FileShare>(`${FILE_BASE}/${fileId}/shares?userId=${encodeURIComponent(userId)}&permission=${permission}`, { method: 'POST' })
}

export async function deleteShare(fileId: string, shareId: string): Promise<void> {
  await fetchJson<void>(`${FILE_BASE}/${fileId}/shares/${shareId}`, { method: 'DELETE' })
}

export async function listSharedWithUser(userId: string): Promise<FileShare[]> {
  return fetchJson<FileShare[]>(`${FILE_BASE}/shared-with/${userId}`)
}

// AI Metadata
export async function getAiMetadata(fileId: string): Promise<AiMetadata> {
  return fetchJson<AiMetadata>(`${FILE_BASE}/${fileId}/ai-metadata`)
}

export async function retryAiProcessing(fileId: string): Promise<AiMetadata> {
  return fetchJson<AiMetadata>(`${FILE_BASE}/${fileId}/ai-retry`, { method: 'POST' })
}

export async function validateAiAnalysis(fileId: string, request: AiAnalysisValidateRequest): Promise<AiMetadata> {
  return fetchJson<AiMetadata>(`${FILE_BASE}/${fileId}/ai-analysis/validate`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(request),
  })
}

export async function reprocessAiAnalysis(fileId: string, request?: AiAnalysisReprocessRequest): Promise<AiMetadata> {
  const payload = request && request.feedback?.trim().length ? { feedback: request.feedback.trim() } : {}
  return fetchJson<AiMetadata>(`${FILE_BASE}/${fileId}/ai-analysis/reprocess`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  })
}

export async function queryAi(request: AiQueryRequest): Promise<AiQueryResponse> {
  return fetchJson<AiQueryResponse>(`${FILE_BASE}/query`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(request)
  })
}

export async function getAiInsightsSummary(since?: number): Promise<AiInsightsSummary> {
  const qs = new URLSearchParams()
  if (since !== undefined) qs.append('since', String(since))
  const path = `${ADMIN_BASE}/ai-insights/summary${qs.toString() ? `?${qs.toString()}` : ''}`
  try {
    return await fetchJson<AiInsightsSummary>(path)
  } catch (error) {
    if (error instanceof ApiError && error.status === 404) {
      return fetchJson<AiInsightsSummary>(`/summary${qs.toString() ? `?${qs.toString()}` : ''}`)
    }
    throw error
  }
}

// Pipeline Monitoring
export async function getProcessingEvents(filters: EventFilters = {}): Promise<ProcessingEventsPage> {
  const qs = new URLSearchParams()
  if (filters.fileId) qs.append('fileId', filters.fileId)
  if (filters.ownerUserId) qs.append('ownerUserId', filters.ownerUserId)
  if (filters.eventType) qs.append('eventType', filters.eventType)
  if (filters.since !== undefined) qs.append('since', String(filters.since))
  if (filters.page !== undefined) qs.append('page', String(filters.page))
  if (filters.size !== undefined) qs.append('size', String(filters.size))

  return fetchJson<ProcessingEventsPage>(`${ADMIN_BASE}/monitoring/events?${qs.toString()}`)
}

export async function getFileProcessingEvents(fileId: string): Promise<ProcessingEvent[]> {
  return fetchJson<ProcessingEvent[]>(`${ADMIN_BASE}/monitoring/events/file/${fileId}`)
}

export async function getPipelineStats(since: number = 24): Promise<PipelineStats> {
  return fetchJson<PipelineStats>(`${ADMIN_BASE}/monitoring/stats?since=${since}`)
}

export async function getTokenGovernanceSummary(since: number = 24): Promise<TokenGovernanceSummary> {
  return fetchJson<TokenGovernanceSummary>(`${ADMIN_BASE}/monitoring/token-governance?since=${since}`)
}

// System Observability
export async function getSystemHealth(refresh: boolean = false): Promise<SystemHealthResponse> {
  const query = refresh ? '?refresh=true' : ''
  return fetchJson<SystemHealthResponse>(`${ADMIN_BASE}/system-health${query}`)
}

