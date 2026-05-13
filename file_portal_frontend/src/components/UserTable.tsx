import { useEffect, useMemo, useState } from 'react'
import { useLocation, Link } from 'react-router'
import { listUsers, deleteUser } from '../API/api'
import { User, UserListResponse, UserFilters } from '../API/types'
import { useAuth } from '../auth/AuthContext'
import PageHeader from './PageHeader'
import ConfirmModal from './ConfirmModal'

interface UserTableProps {
  title?: string
  description?: string
  fetcher?: (filters: UserFilters) => Promise<UserListResponse>
  initialFilters?: UserFilters
}

interface FiltersState extends UserFilters {
  fullName: string
  username: string
  email: string
  role: string
  department: string
  organization: string
  sort: string
  page: number
  size: number
}

export default function UserTable({
  title = 'All Users',
  description = 'Search, review, and manage user accounts across the organization.',
  fetcher = listUsers,
  initialFilters = {}
}: UserTableProps): JSX.Element {
  const [data, setData] = useState<UserListResponse>({ content: [], totalElements: 0, totalPages: 0 })
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [pendingDeleteUserId, setPendingDeleteUserId] = useState<string | null>(null)
  const { user, isAdmin } = useAuth()
  const [filters, setFilters] = useState<FiltersState>({
    fullName: '',
    username: '',
    email: '',
    role: '',
    department: '',
    organization: '',
    sort: 'fullName-asc',
    page: 0,
    size: 10,
    ...initialFilters
  })

  const fetchData = async (): Promise<void> => {
    setLoading(true)
    setError(null)
    try {
      const res = await fetcher({
        fullName: filters.fullName || undefined,
        username: filters.username || undefined,
        email: filters.email || undefined,
        role: filters.role || undefined,
        department: filters.department || undefined,
        organization: filters.organization || undefined,
        sort: filters.sort,
        page: filters.page,
        size: filters.size
      })
      setData(res)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }

  const applyFilters = async (): Promise<void> => {
    setLoading(true)
    setError(null)
    try {
      const res = await fetcher({
        fullName: filters.fullName || undefined,
        username: filters.username || undefined,
        email: filters.email || undefined,
        role: filters.role || undefined,
        department: filters.department || undefined,
        organization: filters.organization || undefined,
        sort: filters.sort,
        page: 0,
        size: filters.size
      })
      setData(res)
      setFilters(f => ({ ...f, page: 0 }))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { fetchData() }, [filters.page, filters.size, filters.sort])

  const location = useLocation()
  useEffect(() => {
    fetchData()
  }, [location.pathname])

  const pages = useMemo(() => {
    const total = data?.totalElements ?? 0
    const ps = filters.size
    const calc = ps ? Math.ceil(total / ps) : 1
    return Math.max(1, calc)
  }, [data, filters.size])

  const onDelete = async (id: string): Promise<void> => {
    if (isAdmin() && user?.id === id) {
      setError('You cannot delete your own admin account.')
      return
    }
    setPendingDeleteUserId(id)
  }

  const confirmDeleteUser = async (): Promise<void> => {
    if (!pendingDeleteUserId) return
    try {
      await deleteUser(pendingDeleteUserId)
      await fetchData()
      setPendingDeleteUserId(null)
    } catch (e) {
      setError((e as Error).message || String(e))
    }
  }

  const items = data.content || []

  return (
    <div className="vstack gap-3">
      <div className="card shadow-sm">
        <div className="card-body">
          <PageHeader
            title={title}
            description={description}
            icon="people"
            actions={
              <div className="d-flex gap-2">
                <Link to="/ui/users/create" className="btn btn-outline-success"><i className="bi bi-plus-lg me-1"></i>Create User</Link>
                <button className="btn btn-outline-primary" onClick={fetchData}><i className="bi bi-arrow-clockwise me-1"></i>Refresh</button>
              </div>
            }
          />
          <hr className="my-4" />
          <div className="row g-3 align-items-end">
            <div className="col-12 col-md-3">
              <label className="form-label">Full Name</label>
              <input className="form-control" value={filters.fullName} onChange={e => setFilters(f => ({ ...f, fullName: e.target.value }))} />
            </div>
            <div className="col-12 col-md-3">
              <label className="form-label">Username</label>
              <input className="form-control" value={filters.username} onChange={e => setFilters(f => ({ ...f, username: e.target.value }))} />
            </div>
            <div className="col-12 col-md-3">
              <label className="form-label">Email</label>
              <input className="form-control" value={filters.email} onChange={e => setFilters(f => ({ ...f, email: e.target.value }))} />
            </div>
            <div className="col-12 col-md-2">
              <label className="form-label">Role</label>
              <select className="form-select" value={filters.role} onChange={e => setFilters(f => ({ ...f, role: e.target.value }))}>
                <option value="">All</option>
                <option value="admin">Admin</option>
                <option value="manager">Manager</option>
                <option value="staff">Staff</option>
              </select>
            </div>
            <div className="col-12 col-md-2">
              <label className="form-label">Department</label>
              <input className="form-control" value={filters.department} onChange={e => setFilters(f => ({ ...f, department: e.target.value }))} />
            </div>
            <div className="col-12 col-md-2">
              <label className="form-label">Organization</label>
              <input className="form-control" value={filters.organization} onChange={e => setFilters(f => ({ ...f, organization: e.target.value }))} />
            </div>
            <div className="col-6 col-md-2">
              <label className="form-label">Sort</label>
              <select className="form-select" value={filters.sort} onChange={e => setFilters(f => ({ ...f, sort: e.target.value }))}>
                <option value="fullName-asc">Name asc</option>
                <option value="fullName-desc">Name desc</option>
                <option value="username-asc">Username asc</option>
                <option value="username-desc">Username desc</option>
                <option value="email-asc">Email asc</option>
                <option value="email-desc">Email desc</option>
                <option value="role-asc">Role asc</option>
                <option value="role-desc">Role desc</option>
              </select>
            </div>
            <div className="col-6 col-md-2">
              <button className="btn btn-primary w-100" onClick={applyFilters}><i className="bi bi-funnel me-1"></i>Filter</button>
            </div>

            {error && <div className="alert alert-danger mt-3">{error}</div>}

            <div className="table-responsive mt-5">
              <table className="table table-hover align-middle">
                <thead>
                  <tr>
                    <th>Full Name</th>
                    <th>Username</th>
                    <th>Email</th>
                    <th>Role</th>
                    <th>Organization</th>
                    <th>Department</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {loading ? (
                    <tr>
                      <td colSpan={7} className="text-center py-4">
                        <div className="d-flex justify-content-center">
                          <div className="spinner-border spinner-border-sm text-secondary" role="status" aria-hidden="true">
                            <span className="visually-hidden">Loading...</span>
                          </div>
                        </div>
                      </td>
                    </tr>
                  ) : (items && items.length > 0) ? (
                    items.map((u: User) => (
                      <tr key={u.id}>
                        <td className="text-dark">{u.fullName}</td>
                        <td className="text-muted small">{u.username}</td>
                        <td className="text-muted small">{u.email}</td>
                        <td><span className="badge bg-secondary">{u.role}</span></td>
                        <td className="small">{u.organization || '—'}</td>
                        <td className="small">{u.department || '—'}</td>
                        <td className="text-end">
                          <div className="d-flex gap-2 justify-content-end">
                            <Link to={`/ui/users/${u.id}/edit`} className="btn btn-sm btn-outline-primary">
                              <i className="bi bi-pencil me-1"></i>Edit
                            </Link>
                            {isAdmin() && user?.id === u.id ? (
                              <button
                                className="btn btn-sm btn-outline-danger"
                                disabled
                                title="You cannot delete your own admin account"
                              >
                                <i className="bi bi-trash me-1"></i>Delete
                              </button>
                            ) : (
                              <button className="btn btn-sm btn-outline-danger" onClick={() => onDelete(u.id)}>
                                <i className="bi bi-trash me-1"></i>Delete
                              </button>
                            )}
                          </div>
                        </td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={7} className="text-center text-muted py-4">
                        <div className="d-flex flex-column align-items-center justify-content-center">
                          <i className="bi bi-person-x" style={{ fontSize: 36, opacity: 0.7 }}></i>
                          <div className="mt-2">No users found</div>
                          <div className="small mt-1 text-muted">Try adjusting your filters.</div>
                        </div>
                      </td>
                    </tr>
                  )}
                </tbody>
              </table>
            </div>

            <div className="d-flex justify-content-between align-items-center mt-3">
              <div className="input-group" style={{ maxWidth: 260 }}>
                <span className="input-group-text">Per page</span>
                <input type="number" className="form-control" value={filters.size} min={1} max={200}
                       onChange={e => setFilters(f => ({ ...f, size: Number(e.target.value), page: 0 }))} />
              </div>
              <div className="btn-group">
                <button className="btn btn-outline-secondary" disabled={filters.page <= 0}
                  onClick={() => setFilters(f => ({ ...f, page: f.page - 1 }))}><i className="bi bi-chevron-left"></i></button>
                <span className="btn btn-outline-secondary disabled">{filters.page + 1} / {pages}</span>
                <button className="btn btn-outline-secondary" disabled={filters.page + 1 >= pages}
                  onClick={() => setFilters(f => ({ ...f, page: f.page + 1 }))}><i className="bi bi-chevron-right"></i></button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <ConfirmModal
        show={Boolean(pendingDeleteUserId)}
        title="Delete user"
        message="Are you sure you want to delete this user?"
        confirmLabel="Delete"
        confirmVariant="danger"
        onCancel={() => setPendingDeleteUserId(null)}
        onConfirm={confirmDeleteUser}
      />
    </div>
  )
}
