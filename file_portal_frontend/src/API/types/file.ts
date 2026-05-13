import type { User } from './user'

export interface FileInfo {
  id: string
  ownerId: string
  department?: string
  organization?: string
  latestFileName?: string
  latestContentType?: string
  latestSize?: number
  latestChecksum?: string
  createdAt?: string
  updatedAt?: string
}

export interface FileListResponse {
  items: FileInfo[]
  totalElements: number
  totalPages: number
  page: number
  pageSize: number
}

export interface FileShare {
  id: string
  file?: FileInfo
  sharedWith: User
  permission: string
  createdAt?: string
  updatedAt?: string
}

export interface DownloadResult {
  blob: Blob
  filename: string
  contentType: string
}

export interface FileFilters {
  filename?: string
  contentType?: string
  sort?: string
  page?: number
  pageSize?: number
  ownerId?: string
  department?: string
  organization?: string
}
