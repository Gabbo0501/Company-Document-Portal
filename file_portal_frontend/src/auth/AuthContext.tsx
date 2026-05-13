import { createContext, useContext, useEffect, useState, ReactNode } from 'react'
import { getUserInfo, getMyUser } from '../API/api'
import { User } from '../API/types'

interface AuthContextType {
  user: User | null
  login: () => void
  logout: () => void
  isAdmin: () => boolean
  isManager: () => boolean
  isStaff: () => boolean
}

const AuthCtx = createContext<AuthContextType | null>(null)

interface AuthProviderProps {
  children: ReactNode
}

export function AuthProvider({ children }: AuthProviderProps): JSX.Element {
  const [user, setUser] = useState<User | null>(null)

  useEffect(() => {
    let mounted = true

    async function fetchUser() {
      try {
        const info = await getUserInfo()
        if (!info) {
          if (mounted) setUser(null)
          return
        }

        // prefer stable id fields from token: sub or id
        const subjectId = (info.sub || info.id || null) as string | null

        // Try to fetch DB-backed user by calling /api/users/me which uses the session (cookie)
        if (subjectId) {
          try {
            const dbUser = await getMyUser()
            if (mounted) setUser(dbUser)
          } catch (e) {
            // Could not fetch user details (e.g., 401, 403) - user not authenticated
            if (mounted) setUser(null)
          }
        }
      } catch (e) {
        // getUserInfo failed (401/network error) - user not authenticated, no need to log
        if (mounted) setUser(null)
      }
    }
    fetchUser()

    return () => { mounted = false }
  }, [])

  const login = (): void => {
    window.location.href = 'http://localhost:8080/oauth2/authorization/gateway-client'
  }

  const logout = (): void => {
    window.location.href = 'http://localhost:8080/logout'
  }

  const isAdmin = (): boolean => !!user && user.role?.toLowerCase() === 'admin'
  const isManager = (): boolean => !!user && user.role?.toLowerCase() === 'manager'
  const isStaff = (): boolean => !!user && user.role?.toLowerCase() === 'staff'

  return (
    <AuthCtx.Provider value={{
      user,
      login,
      logout,
      isAdmin,
      isManager,
      isStaff
    }}>
      {children}
    </AuthCtx.Provider>
  )
}

export function useAuth(): AuthContextType {
  const ctx = useContext(AuthCtx)
  if (!ctx) {
    throw new Error('useAuth must be used within an AuthProvider')
  }
  return ctx
}

