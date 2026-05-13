export interface User {
  id: string
  fullName: string
  email: string
  username: string
  organization?: string
  role: string
  department?: string
  storageQuota?: number
  notes?: string
  createdAt?: string
  updatedAt?: string
}

export interface CreateUserPayload {
  fullName: string
  email: string
  username: string
  password: string
  organization?: string
  role?: string
  department?: string
  storageQuota?: number
  notes?: string
}

export interface UserListResponse {
  content: User[]
  totalElements: number
  totalPages: number
}

export interface UserFilters {
  fullName?: string
  email?: string
  username?: string
  role?: string
  department?: string
  organization?: string
  sort?: string
  page?: number
  size?: number
}
