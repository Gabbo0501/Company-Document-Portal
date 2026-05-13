import { useAuth } from '../auth/AuthContext'

const HIGHLIGHTS = [
  {
    icon: 'folder2-open',
    title: 'Your files',
    description: 'Browse personal, shared, and department documents from the same workspace.',
  },
  {
    icon: 'people',
    title: 'Sharing',
    description: 'Collaborate with other users while keeping access scoped to the right roles.',
  },
  {
    icon: 'robot',
    title: 'AI tools',
    description: 'Ask questions on your documents, review metadata, and inspect processing activity.',
  },
] as const

export default function LandingPage(): JSX.Element {
  const { login } = useAuth()

  return (
    <div className="container py-5">
      <div className="card shadow-sm border-0 overflow-hidden">
        <div className="card-body p-4 p-lg-5">
          <div className="row g-4 g-lg-5 align-items-center">
            <div className="col-12 col-lg-7">
              <div className="text-uppercase text-secondary small fw-semibold mb-2">Welcome</div>
              <h1 className="display-6 fw-semibold mb-3">WA2 Files</h1>
              <p className="lead text-secondary mb-3">
                A simple place to manage files, share documents, and use the AI features available in the portal.
              </p>
              <p className="text-secondary mb-4">
                Log in to access your workspace.
              </p>

              <div className="d-flex flex-column flex-sm-row gap-3">
                <button className="btn btn-primary btn-lg px-4" onClick={login}>
                  <i className="bi bi-box-arrow-in-right me-2"></i>
                  Log in
                </button>
              </div>
            </div>

            <div className="col-12 col-lg-5">
              <div className="rounded-4 border bg-body-tertiary p-4 h-100">
                <div className="d-flex align-items-center gap-3 mb-3">
                  <div
                    className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center"
                    style={{ width: 52, height: 52 }}
                  >
                    <i className="bi bi-grid-1x2"></i>
                  </div>
                  <div>
                    <div className="fw-semibold">Inside the portal</div>
                    <div className="small text-secondary">A quick overview of the main areas you can work with after login.</div>
                  </div>
                </div>

                <div className="d-flex flex-column gap-3">
                  {HIGHLIGHTS.map(item => (
                    <div key={item.title} className="rounded-4 bg-white border p-3">
                      <div className="d-flex align-items-start gap-3">
                        <div
                          className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center flex-shrink-0"
                          style={{ width: 40, height: 40 }}
                        >
                          <i className={`bi bi-${item.icon}`}></i>
                        </div>
                        <div>
                          <div className="fw-semibold mb-1">{item.title}</div>
                          <div className="small text-secondary">{item.description}</div>
                        </div>
                      </div>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  )
}
