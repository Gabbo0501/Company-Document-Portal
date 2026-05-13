import { NavLink } from 'react-router'
import { useAuth } from '../auth/AuthContext'

export default function Navbar(): JSX.Element | null {
  const { user, logout, isAdmin, isManager, isStaff } = useAuth()

  return (
    <nav className="navbar navbar-expand-lg navbar-dark bg-primary">
      <div className="container">
        <span className="navbar-brand fw-semibold">WA2 Files</span>
        <button className="navbar-toggler" type="button" data-bs-toggle="collapse" data-bs-target="#nav" aria-controls="nav" aria-expanded="false" aria-label="Toggle navigation">
          <span className="navbar-toggler-icon"></span>
        </button>
        <div className="collapse navbar-collapse" id="nav">
          {isAdmin() ? (
            <>
              <ul className="navbar-nav me-auto mb-2 mb-lg-0">
                <li className="nav-item"><NavLink end className="nav-link" to="/ui/">Files</NavLink></li>
                <li className="nav-item"><NavLink end className="nav-link" to="/ui/users">Users</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/ai">AI Q&amp;A</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/ai-insights">Insights</NavLink></li>
              </ul>
              <div className="d-flex align-items-center gap-2">
                <span className="badge bg-light text-dark">{user?.fullName} ADMIN</span>
                <button className="btn btn-outline-light btn-sm" onClick={logout}>Logout</button>
              </div>
            </>
          ) : isManager() ? (
            <>
              <ul className="navbar-nav me-auto mb-2 mb-lg-0">
                <li className="nav-item"><NavLink end className="nav-link" to="/ui/">My Files</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/department">Department Files</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/upload">Upload</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/ai">AI Q&amp;A</NavLink></li>
              </ul>
              <div className="d-flex align-items-center gap-2">
                <span className="badge bg-light text-dark">{user?.fullName} MANAGER</span>
                <button className="btn btn-outline-light btn-sm" onClick={logout}>Logout</button>
              </div>
            </>
          ) : isStaff() ? (
            <>
              <ul className="navbar-nav me-auto mb-2 mb-lg-0">
                <li className="nav-item"><NavLink end className="nav-link" to="/ui/">My Files</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/department">Department Files</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/upload">Upload</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/shared">Shared With Me</NavLink></li>
                <li className="nav-item"><NavLink className="nav-link" to="/ui/ai">AI Q&amp;A</NavLink></li>
              </ul>
              <div className="d-flex align-items-center gap-2">
                <span className="badge bg-light text-dark">{user?.fullName} STAFF</span>
                <button className="btn btn-outline-light btn-sm" onClick={logout}>Logout</button>
              </div>
            </>
          ) : null}
        </div>
      </div>
    </nav>
  )
}

