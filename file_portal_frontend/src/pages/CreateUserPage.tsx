import { useState, FormEvent } from 'react'
import { createUser } from '../API/api'
import { ApiError } from '../API/types'
import { useNavigate } from 'react-router'
import PageHeader from '../components/PageHeader'

export default function CreateUserPage(): JSX.Element {
  const navigate = useNavigate()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [organization, setOrganization] = useState('')
  const [role, setRole] = useState('STAFF')
  const [department, setDepartment] = useState('')
  const [notes, setNotes] = useState('')
  const [error, setError] = useState('')
  const [success, setSuccess] = useState('')
  const [username, setUsername] = useState('')

  const requiredFieldsValid = Boolean(fullName.trim() && username.trim() && email.trim() && password.trim() && organization.trim() && role)

  const submit = (e: FormEvent<HTMLFormElement>): void => {
    e.preventDefault()
    setError(''); setSuccess('')
    if (!fullName.trim() || !email.trim() || !password.trim() || !role || !username.trim() || !organization.trim()) {
      setError('Fill required fields (name, email, username, password, organization, role)');
      return 
    }
    const usernameRegex = /^[a-zA-Z0-9._-]+$/;
    if (!usernameRegex.test(username)) {
      setError('Username can only contain letters, numbers, dots, hyphens, and underscores. No spaces allowed.');
      return;
    }
    if (password.length < 6) {
      setError('Password must be at least 6 characters')
      return
    }
    (async () => {
      try {
        await createUser({
          fullName,
          email,
          username,
          password,
          organization,
          role,
          department: department || undefined,
          notes: notes || undefined
        })
        setSuccess('User created')
        navigate('/ui/users')
      } catch (err) {
        if (err instanceof ApiError) {
          const body = err.body as Record<string, unknown> | null
          const detail = body && (body.message || body.error) ? String(body.message || body.error) : (body ? JSON.stringify(body) : err.message)
          setError(`${err.status} — ${detail}`)
        } else {
          setError((err as Error).message || 'Failed to create user')
        }
      }
    })()
  }

  return (
    <div className="row justify-content-center">
      <div className="col-12">
        <div className="card shadow-sm">
          <div className="card-body p-4">
            <PageHeader
              title="Create User"
              description="Add a new account and assign the initial role, scope and more"
              icon="person-plus"
            />
            <hr className="my-4" />
            <form onSubmit={submit} className="row g-3">
              <div className="col-12 col-lg-6">
                <label className="form-label">Full name</label>
                <input className="form-control" value={fullName} onChange={e => setFullName(e.target.value)} />
              </div>
              <div className="col-12 col-lg-6">
                <label className="form-label">Username</label>
                <input className="form-control" value={username} onChange={e => setUsername(e.target.value)} placeholder="Keycloak username" />
              </div>
              <div className="col-12 col-lg-6">
                <label className="form-label">Email</label>
                <input type="email" className="form-control" value={email} onChange={e => setEmail(e.target.value)} />
              </div>
              <div className="col-12">
                <label className="form-label">Password</label>
                <input type="password" className="form-control" value={password} onChange={e => setPassword(e.target.value)} placeholder="Min 6 characters" />
              </div>
              <div className="col-12 col-lg-6">
                <label className="form-label">Organization</label>
                <input className="form-control" value={organization} onChange={e => setOrganization(e.target.value)} />
              </div>
              <div className="col-12 col-lg-6">
                <label className="form-label">Department (optional)</label>
                <input className="form-control" value={department} onChange={e => setDepartment(e.target.value)} />
              </div>
              <div className="col-12 col-md-6">
                <label className="form-label">Role</label>
                <select className="form-select" value={role} onChange={e => setRole(e.target.value)}>
                  <option value="STAFF">STAFF</option>
                  <option value="MANAGER">MANAGER</option>
                  <option value="ADMIN">ADMIN</option>
                </select>
              </div>
              <div className="col-12">
                <label className="form-label">Notes (optional)</label>
                <input className="form-control" value={notes} onChange={e => setNotes(e.target.value)} />
              </div>
              {error && (
                <div className="col-12 mt-2">
                  <div className="alert alert-danger mb-0">{error}</div>
                </div>
              )}
              {success && (
                <div className="col-12 mt-2">
                  <div className="alert alert-success mb-0">{success}</div>
                </div>
              )}
              <div className="col-12 d-flex gap-2 mt-5">
                <button className="btn btn-primary flex-grow-1" type="submit" disabled={!requiredFieldsValid}>Create user</button>
                <button
                  className="btn btn-outline-secondary"
                  type="button"
                  onClick={() => navigate('/ui/users')}
                >
                  Cancel
                </button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  )
}

