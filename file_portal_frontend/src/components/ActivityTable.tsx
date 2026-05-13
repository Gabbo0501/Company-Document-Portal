import React, { Fragment, useEffect, useMemo, useState } from 'react'

export interface ActivityColumn<T> {
  header: string
  render: (item: T, index?: number) => React.ReactNode
  className?: string
  minWidth?: number
}

export interface ActivityFilter<T> {
  id: string
  label: string
  options: Array<{ value: string; label: string }>
  filterFn: (item: T, value: string) => boolean
}

interface ActivityTableProps<T> {
  data: T[]
  columns: Array<ActivityColumn<T>>
  getKey: (item: T) => string
  emptyMessage: string
  title?: string
  initialPageSize?: number
  filters?: Array<ActivityFilter<T>>
  renderExpandedRow?: (item: T, index: number) => React.ReactNode
}

function formatDate(value: string): string {
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value
  return date.toLocaleString()
}

export { formatDate }

export default function ActivityTable<T>({
  data,
  columns,
  getKey,
  emptyMessage,
  title,
  initialPageSize = 10,
  filters = [],
  renderExpandedRow,
}: ActivityTableProps<T>): JSX.Element {
  const [page, setPage] = useState(0)
  const [pageSize, setPageSize] = useState(initialPageSize)
  const [filterValues, setFilterValues] = useState<Record<string, string>>({})
  const [expandedKey, setExpandedKey] = useState<string | null>(null)

  useEffect(() => {
    setPageSize(initialPageSize)
  }, [initialPageSize])

  useEffect(() => {
    setPage(0)
  }, [pageSize, data, filterValues])

  const filteredData = useMemo(() => {
    return data.filter(item => {
      return filters.every(filter => {
        const value = filterValues[filter.id]
        if (!value) return true
        return filter.filterFn(item, value)
      })
    })
  }, [data, filters, filterValues])

  const totalPages = Math.max(1, Math.ceil(filteredData.length / pageSize))
  const safePage = Math.min(page, totalPages - 1)

  useEffect(() => {
    if (safePage !== page) setPage(safePage)
  }, [page, safePage])

  const paginatedData = useMemo(() => {
    const start = safePage * pageSize
    return filteredData.slice(start, start + pageSize)
  }, [filteredData, safePage, pageSize])

  useEffect(() => {
    if (!expandedKey) return
    const stillVisible = paginatedData.some(item => getKey(item) === expandedKey)
    if (!stillVisible) setExpandedKey(null)
  }, [expandedKey, paginatedData, getKey])

  const handleFilterChange = (filterId: string, value: string) => {
    setFilterValues(prev => ({ ...prev, [filterId]: value }))
  }

  return (
    <div className="d-flex flex-column gap-2">
      <div className="d-flex flex-column flex-md-row justify-content-between align-items-md-end gap-3">
        <div>
          {title ? <h4 className="h6 mb-1">{title}</h4> : null}
          <div className="small text-secondary">
            Showing {paginatedData.length} of {filteredData.length} {filteredData.length === 1 ? 'item' : 'items'}
          </div>
        </div>
        {filters.length > 0 && (
          <div className="d-flex gap-2 flex-wrap">
            {filters.map(filter => (
              <div key={filter.id}>
                <label className="form-label small text-secondary mb-1" htmlFor={filter.id}>
                  {filter.label}
                </label>
                <select
                  id={filter.id}
                  className="form-select"
                  value={filterValues[filter.id] || ''}
                  onChange={event => handleFilterChange(filter.id, event.target.value)}
                >
                  {filter.options.map(option => (
                    <option key={option.value} value={option.value}>
                      {option.label}
                    </option>
                  ))}
                </select>
              </div>
            ))}
          </div>
        )}
      </div>

      {filteredData.length === 0 ? (
        <p className="text-secondary mb-0">{emptyMessage}</p>
      ) : (
        <>
          <div className="mt-1">
            <table className="table align-middle mb-0" style={{ tableLayout: 'auto' }}>
              <thead>
                <tr>
                  {renderExpandedRow ? <th style={{ width: 56 }} aria-label="Expand row"></th> : null}
                  {columns.map((column, index) => (
                    <th key={index} style={{ minWidth: column.minWidth }}>
                      {column.header}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {paginatedData.map((item, index) => (
                  <Fragment key={getKey(item)}>
                    <tr key={getKey(item)}>
                      {renderExpandedRow ? (
                        <td className="py-3">
                          <button
                            type="button"
                            className="btn btn-sm btn-outline-secondary"
                            aria-expanded={expandedKey === getKey(item)}
                            aria-label={expandedKey === getKey(item) ? 'Collapse details' : 'Expand details'}
                            onClick={() => setExpandedKey(current => (current === getKey(item) ? null : getKey(item)))}
                          >
                            <i className={`bi ${expandedKey === getKey(item) ? 'bi-chevron-up' : 'bi-chevron-down'}`}></i>
                          </button>
                        </td>
                      ) : null}
                      {columns.map((column, colIndex) => (
                        <td
                          key={colIndex}
                          className={column.className || 'py-3'}
                          style={{ wordWrap: 'break-word', whiteSpace: 'normal', maxWidth: '300px' }}
                        >
                          {column.render(item, safePage * pageSize + index)}
                        </td>
                      ))}
                    </tr>
                    {renderExpandedRow && expandedKey === getKey(item) ? (
                      <tr key={`${getKey(item)}-expanded`}>
                        <td colSpan={columns.length + 1} className="bg-body-tertiary">
                          {renderExpandedRow(item, safePage * pageSize + index)}
                        </td>
                      </tr>
                    ) : null}
                  </Fragment>
                ))}
              </tbody>
            </table>
          </div>

          <div className="d-flex justify-content-between align-items-center mt-3 gap-3 flex-wrap">
            <div className="input-group" style={{ maxWidth: 220 }}>
              <span className="input-group-text">Per page</span>
              <input
                id="activityPageSize"
                className="form-control"
                value={pageSize}
                type="number"
                min={1}
                max={200}
                onChange={event => setPageSize(Math.max(1, Number(event.target.value) || 1))}
              />
            </div>

            <div className="btn-group">
              <button
                type="button"
                className="btn btn-outline-secondary"
                onClick={() => setPage(current => Math.max(0, current - 1))}
                disabled={safePage === 0}
              >
                <i className="bi bi-chevron-left"></i>
              </button>
              <span className="btn btn-outline-secondary disabled">
                {safePage + 1} / {totalPages}
              </span>
              <button
                type="button"
                className="btn btn-outline-secondary"
                onClick={() => setPage(current => Math.min(totalPages - 1, current + 1))}
                disabled={safePage >= totalPages - 1}
              >
                <i className="bi bi-chevron-right"></i>
              </button>
            </div>
          </div>
        </>
      )}
    </div>
  )
}
