interface PageHeaderProps {
  title: string
  description?: string
  icon: string
  actions?: JSX.Element
}

export default function PageHeader({
  title,
  description,
  icon,
  actions,
}: PageHeaderProps): JSX.Element {
  return (
    <div className="d-flex flex-column flex-lg-row justify-content-between align-items-lg-center gap-4">
      <div className="d-flex align-items-start gap-3">
        <div
          className="rounded-3 bg-primary-subtle text-primary d-inline-flex align-items-center justify-content-center flex-shrink-0"
          style={{ width: 48, height: 48 }}
        >
          <i className={`bi bi-${icon} fs-4`} aria-hidden="true"></i>
        </div>
        <div>
          <h2 className="h3 mb-1">{title}</h2>
          {description ? <p className="text-secondary mb-0">{description}</p> : null}
        </div>
      </div>
      {actions ? (
        <div className="d-flex flex-column align-items-stretch align-items-lg-end gap-2 ms-lg-auto">
          {actions}
        </div>
      ) : null}
    </div>
  )
}
