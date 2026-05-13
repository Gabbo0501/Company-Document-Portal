import { useState, FormEvent, useEffect } from 'react'
import { getUserById, updateUser } from '../API/api'
import { ApiError } from '../API/types'
import { useNavigate, useParams } from 'react-router'
import PageHeader from '../components/PageHeader'
import { useAuth } from '../auth/AuthContext.tsx'

export default function EditUserPage(): JSX.Element {
    const navigate = useNavigate()
    const { id } = useParams<{ id: string }>()
    const { user } = useAuth()
    const isSelf = user?.id === id

    const [loading, setLoading] = useState(true)
    const [fullName, setFullName] = useState('')
    const [username, setUsername] = useState('')
    const [email, setEmail] = useState('')
    const [password, setPassword] = useState('')
    const [organization, setOrganization] = useState('')
    const [role, setRole] = useState('STAFF')
    const [department, setDepartment] = useState('')
    const [notes, setNotes] = useState('')
    const [error, setError] = useState('')
    const [success, setSuccess] = useState('')

    const [originalData, setOriginalData] = useState({
        fullName: '',
        username: '',
        email: '',
        organization: '',
        role: 'STAFF',
        department: '',
        notes: ''
    })

    useEffect(() => {
        if (!id) return

        ;(async () => {
            try {
                setLoading(true)

                const user = await getUserById(id)

                const data = {
                    fullName: user.fullName,
                    username: user.username,
                    email: user.email,
                    organization: user.organization || '',
                    role: user.role,
                    department: user.department || '',
                    notes: user.notes || ''
                }

                setFullName(data.fullName)
                setUsername(data.username)
                setEmail(data.email)
                setOrganization(data.organization)
                setRole(data.role)
                setDepartment(data.department)
                setNotes(data.notes)
                setOriginalData(data)
            } catch (err) {
                setError((err as Error).message || 'Failed to load user')
            } finally {
                setLoading(false)
            }
        })()
    }, [id])

    const hasChanges = (): boolean => {
        return (
            fullName !== originalData.fullName ||
            username !== originalData.username ||
            email !== originalData.email ||
            password.trim() !== '' ||
            organization !== originalData.organization ||
            (!isSelf && role !== originalData.role) ||
            department !== originalData.department ||
            notes !== originalData.notes
        )
    }

    const requiredFieldsValid = Boolean(
        fullName.trim() &&
        username.trim() &&
        email.trim() &&
        organization.trim() &&
        role
    )

    const submit = (e: FormEvent<HTMLFormElement>): void => {
        e.preventDefault()
        setError('')
        setSuccess('')

        if (!id) {
            setError('User ID missing')
            return
        }

        if (!fullName.trim() || !username.trim() || !email.trim() || !organization.trim() || !role) {
            setError('Fill required fields')
            return
        }

        if (password.trim() !== '' && password.length < 6) {
            setError('Password must be at least 6 characters or leave empty')
            return
        }

        ;(async () => {
            try {
                const updatePayload: Record<string, unknown> = {
                    fullName,
                    username,
                    email,
                    organization,
                    department: department || undefined,
                    notes: notes || undefined
                }

                if (!isSelf) {
                    updatePayload.role = role
                }

                if (password.trim() !== '') {
                    updatePayload.password = password
                }

                await updateUser(id, updatePayload)

                setSuccess('User updated successfully')
                setTimeout(() => navigate('/ui/users'), 1500)
            } catch (err) {
                if (err instanceof ApiError) {
                    const body = err.body as Record<string, unknown> | null
                    const detail =
                        body && (body.message || body.error)
                            ? String(body.message || body.error)
                            : body
                                ? JSON.stringify(body)
                                : err.message

                    setError(`${err.status} — ${detail}`)
                } else {
                    setError((err as Error).message || 'Failed to update user')
                }
            }
        })()
    }

    if (loading) {
        return (
            <div className="row justify-content-center">
                <div className="col-12">
                    <div className="card shadow-sm">
                        <div className="card-body p-4 text-center">
                            <PageHeader
                                title="Edit User"
                                description="Update account details, role, and optional password without losing the current profile context."
                                icon="person-gear"
                            />
                            <hr className="my-4" />
                            <div className="spinner-border text-secondary" role="status">
                                <span className="visually-hidden">Loading...</span>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        )
    }

    return (
        <div className="row justify-content-center">
            <div className="col-12">
                <div className="card shadow-sm">
                    <div className="card-body p-4">
                        <PageHeader
                            title="Edit User"
                            description="Review the current account information and save only the changes you really need."
                            icon="person-gear"
                        />
                        <hr className="my-4" />

                        <form onSubmit={submit} className="row g-3">
                            <div className="col-12 col-lg-6">
                                <label className="form-label">Full name</label>
                                <input
                                    className="form-control"
                                    value={fullName}
                                    onChange={e => setFullName(e.target.value)}
                                />
                            </div>

                            <div className="col-12 col-lg-6">
                                <label className="form-label">Username</label>
                                <input
                                    className="form-control"
                                    value={username}
                                    onChange={e => setUsername(e.target.value)}
                                />
                            </div>

                            <div className="col-12 col-lg-6">
                                <label className="form-label">Email</label>
                                <input
                                    type="email"
                                    className="form-control"
                                    value={email}
                                    onChange={e => setEmail(e.target.value)}
                                />
                            </div>

                            <div className="col-12 col-lg-6">
                                <label className="form-label">Organization</label>
                                <input
                                    className="form-control"
                                    value={organization}
                                    onChange={e => setOrganization(e.target.value)}
                                />
                            </div>

                            <div className="col-12">
                                <label className="form-label">New Password (leave empty to keep current)</label>
                                <input
                                    type="password"
                                    className="form-control"
                                    value={password}
                                    onChange={e => setPassword(e.target.value)}
                                    placeholder="Min 6 characters or leave empty"
                                />
                            </div>

                            <div className="col-12 col-lg-6">
                                <label className="form-label">Department (optional)</label>
                                <input
                                    className="form-control"
                                    value={department}
                                    onChange={e => setDepartment(e.target.value)}
                                />
                            </div>

                            <div className="col-12 col-lg-6">
                                <label className="form-label">Role</label>
                                <select
                                    className="form-select"
                                    value={role}
                                    onChange={e => setRole(e.target.value)}
                                    disabled={isSelf}
                                >
                                    <option value="STAFF">STAFF</option>
                                    <option value="MANAGER">MANAGER</option>
                                    <option value="ADMIN">ADMIN</option>
                                </select>

                                {isSelf && (
                                    <div className="form-text text-muted">
                                        You cannot edit your own role.
                                    </div>
                                )}
                            </div>

                            <div className="col-12">
                                <label className="form-label">Notes (optional)</label>
                                <input
                                    className="form-control"
                                    value={notes}
                                    onChange={e => setNotes(e.target.value)}
                                />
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
                                <button
                                    className="btn btn-primary flex-grow-1"
                                    type="submit"
                                    disabled={!hasChanges() || !requiredFieldsValid}
                                >
                                    Update user
                                </button>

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