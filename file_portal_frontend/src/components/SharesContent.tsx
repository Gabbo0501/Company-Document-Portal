import { useState, useEffect } from 'react'
import { createShare, deleteShare, listUsers } from '../API/api'
import { ApiError } from '../API/types'
import type { FileShare, User } from '../API/types'

interface Props {
  fileId: string
  ownerId: string
  currentUserId: string
  shares: FileShare[]
  onSharesChanged: () => Promise<void>
}

export default function SharesContent({ fileId, ownerId, currentUserId, shares, onSharesChanged }: Props): JSX.Element {
  const [newShare, setNewShare] = useState({ userId: '', permission: 'READ' })
  const [status, setStatus] = useState('')
  const [statusType, setStatusType] = useState('')
  const [availableUsers, setAvailableUsers] = useState<User[]>([])
  const [loadingUsers, setLoadingUsers] = useState(false)

  // Fetch all users to populate the select dropdown
  useEffect(() => {
    let active = true
    const fetchUsers = async () => {
      setLoadingUsers(true)
      try {
        let allUsers: User[] = []
        let page = 0
        const size = 100 // fetch 100 users per page
        let hasMore = true

        while (hasMore) {
          const res = await listUsers({ page, size })
          allUsers = [...allUsers, ...res.content]
          if (res.content.length < size) {
            hasMore = false
          } else {
            page++
          }
        }

        if (active) {
          setAvailableUsers(allUsers)
        }
      } catch (err) {
        console.error('Failed to fetch users:', err)
      } finally {
        if (active) setLoadingUsers(false)
      }
    }
    fetchUsers()
    return () => { active = false }
  }, [])

  const unsharedUsers = availableUsers.filter(
    u => u.id !== ownerId && !shares.some(s => s.sharedWith.id === u.id) && u.role === 'STAFF'
  )

  const addShare = async (): Promise<void> => {
    try {
      await createShare(fileId, newShare.userId, newShare.permission)
      await onSharesChanged()
      setNewShare({ userId: '', permission: 'READ' })
      setStatus('Share added')
      setStatusType('success')
    } catch (err) {
      if (err instanceof ApiError) {
        const body = err.body as Record<string, unknown> | null
        const detail = body && (body.message || body.error) ? String(body.message || body.error) : (body ? JSON.stringify(body) : err.message)
        setStatus(detail || err.message)
      } else {
        setStatus((err as Error)?.message || String(err))
      }
      setStatusType('danger')
    }
  }

  const removeShare = async (shareId: string): Promise<void> => {
    await deleteShare(fileId, shareId)
    await onSharesChanged()
  }

  return (
    <>
      <div className="row g-2 align-items-end">
        <div className="col-12 col-md-6">
          <label className="form-label">User</label>
          <select
            className="form-select"
            value={newShare.userId}
            onChange={e => setNewShare(s => ({ ...s, userId: e.target.value }))}
            disabled={loadingUsers || unsharedUsers.length === 0}
          >
            <option value="">Select a user...</option>
            {unsharedUsers.map(u => (
              <option key={u.id} value={u.id}>{u.fullName} ({u.email})</option>
            ))}
          </select>
        </div>
        <div className="col-6 col-md-3">
          <label className="form-label">Permission</label>
          <select
            className="form-select"
            value={newShare.permission}
            onChange={e => setNewShare(s => ({ ...s, permission: e.target.value }))}
          >
            <option value="READ">READ</option>
            <option value="WRITE">WRITE</option>
          </select>
        </div>
        <div className="col-6 col-md-3">
          <button
            className="btn btn-success w-100"
            onClick={addShare}
            disabled={!newShare.userId}
          >
            Add share
          </button>
        </div>
      </div>

      <ul className="list-group mt-3">
        {shares.map(sh => (
          <li key={sh.id} className="list-group-item d-flex justify-content-between align-items-center">
            <div>
              <div className = 'fw-semibold'>{sh.sharedWith.fullName} <span className = 'fw-normal'>({sh.sharedWith.organization || 'No organization'} - {sh.sharedWith.department || 'No department'})</span></div>
              <div className="small text-muted">Rights: {sh.permission}</div>
            </div>
            {ownerId === currentUserId && (
              <button className="btn btn-sm btn-outline-danger" onClick={() => removeShare(sh.id)}>Remove</button>
            )}
          </li>
        ))}
        {shares.length === 0 && <li className="list-group-item text-muted">No shares</li>}
      </ul>

      {status && (
        <div className={`mt-3 alert ${statusType === 'danger' ? 'alert-danger' : statusType === 'success' ? 'alert-success' : 'alert-info'}`} role="alert">
          {status}
        </div>
      )}
    </>
  )
}
