import { useNavigate } from 'react-router'

export default function NotFoundPage(): JSX.Element {
  const navigate = useNavigate();

  return (
    <div className="d-flex align-items-center justify-content-center" style={{ minHeight: '60vh' }}>
      <div className="text-center">
        <h1 className="display-6">404</h1>
        <p className="h5">Page not found</p>
        <p className="text-muted">Sorry, the page you requested does not exist.</p>
        <div className="mt-3">
          <div className="btn btn-primary me-2" onClick={() => navigate('/ui/')}>
            Go To Home
          </div>
        </div>
      </div>
    </div>
  )
}

