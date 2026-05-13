export class ApiError extends Error {
  status: number
  body: Record<string, unknown> | string | null

  constructor(status: number, body: Record<string, unknown> | string | null, message?: string) {
    super(message || (typeof body === 'object' && body && (body.message || body.error) ? String(body.message || body.error) : `HTTP ${status}`))
    this.name = 'ApiError'
    this.status = status
    this.body = body
  }
}
