import { AiProcessingStatus } from '../API/types'
import { getAiStatusInfo } from '../utils/ai'

interface AiStatusBadgeProps {
  status: AiProcessingStatus
  showLabel?: boolean
  size?: 'sm' | 'md'
}

export default function AiStatusBadge({ 
  status, 
  showLabel = false,
  size = 'sm' 
}: AiStatusBadgeProps): JSX.Element {
  const info = getAiStatusInfo(status)
  
  const badgeClass = size === 'sm' 
    ? `badge bg-${info.color} text-white bg-opacity-75`
    : `badge bg-${info.color} text-white`

  return (
    <span className={badgeClass} title={`AI: ${info.label}`}>
      <i className={`bi bi-${info.icon}${showLabel ? ' me-1' : ''}`}></i>
      {showLabel && info.label}
    </span>
  )
}
