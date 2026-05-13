import { AiProcessingStatus, SensitivityLevel } from '../API/types'

export function getAiStatusInfo(status: AiProcessingStatus): { label: string; color: string; icon: string } {
  switch (status) {
    case 'PENDING':
      return { label: 'Pending', color: 'warning', icon: 'hourglass-split' }
    case 'PROCESSING':
      return { label: 'Processing', color: 'info', icon: 'arrow-repeat' }
    case 'COMPLETED':
      return { label: 'Completed', color: 'success', icon: 'check-circle' }
    case 'FAILED':
      return { label: 'Failed', color: 'danger', icon: 'x-circle' }
    case 'UNSUPPORTED':
      return { label: 'Unsupported', color: 'secondary', icon: 'slash-circle' }
    default:
      return { label: 'Unknown', color: 'secondary', icon: 'question-circle' }
  }
}

export function getSensitivityInfo(sensitivity: SensitivityLevel | null | undefined): { label: string; color: string; icon: string } {
  switch (sensitivity) {
    case 'PUBLIC':
      return { label: 'Public', color: 'secondary', icon: 'globe' }
    case 'INTERNAL':
      return { label: 'Internal', color: 'secondary', icon: 'building' }
    case 'CONFIDENTIAL':
      return { label: 'Confidential', color: 'warning', icon: 'lock' }
    case 'HIGHLY_CONFIDENTIAL':
      return { label: 'Highly Confidential', color: 'danger', icon: 'shield-lock' }
    default:
      return { label: 'Not classified', color: 'secondary', icon: 'question-circle' }
  }
}
